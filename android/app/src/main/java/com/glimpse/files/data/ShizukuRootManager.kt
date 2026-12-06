package com.glimpse.files.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileOutputStream

enum class ShizukuConnectionState {
    NotInstalled,
    NotRunning,
    PermissionRequired,
    Connecting,
    ConnectedRoot,
    ConnectedShell
}

object ShizukuRootManager {
    private const val SHIZUKU_PERMISSION_REQUEST_CODE = 42071
    private const val SHIZUKU_MANAGER_PKG = "moe.shizuku.privileged.api"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var initialized = false
    private var wantEnabled = false

    @Volatile
    private var remoteBinder: IBinder? = null

    var state by mutableStateOf(ShizukuConnectionState.NotRunning)
        private set

    var shizukuUid by mutableStateOf(-1)
        private set

    val isConnected: Boolean
        get() = remoteBinder?.isBinderAlive == true &&
            (state == ShizukuConnectionState.ConnectedRoot || state == ShizukuConnectionState.ConnectedShell)

    val isRootPrivileged: Boolean
        get() = isConnected && shizukuUid == 0

    private var onPermissionResultCallback: ((Boolean) -> Unit)? = null

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        postMain { refreshState(autoBindIfEnabled = true) }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        remoteBinder = null
        postMain {
            shizukuUid = -1
            refreshState(autoBindIfEnabled = false)
        }
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { reqCode, grantResult ->
        if (reqCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            postMain {
                if (granted) {
                    refreshState(autoBindIfEnabled = true)
                } else {
                    refreshState(autoBindIfEnabled = false)
                }
                onPermissionResultCallback?.invoke(granted)
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remoteBinder = service
            val uid = queryRemoteUid(service)
            postMain {
                shizukuUid = uid
                state = when {
                    service == null || !service.isBinderAlive -> ShizukuConnectionState.NotRunning
                    uid == 0 -> ShizukuConnectionState.ConnectedRoot
                    else -> ShizukuConnectionState.ConnectedShell
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteBinder = null
            postMain {
                shizukuUid = -1
                refreshState(autoBindIfEnabled = false)
            }
        }
    }

    private fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun buildServiceArgs(ctx: Context): Shizuku.UserServiceArgs {
        return Shizuku.UserServiceArgs(
            ComponentName(ctx.packageName, ShizukuFileService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("root_fs")
            .debuggable(false)
            .version(1)
            .tag("glimpse_root_fs")
    }

    fun init(ctx: Context, enabled: Boolean, onPermResult: (Boolean) -> Unit) {
        appContext = ctx.applicationContext
        wantEnabled = enabled
        onPermissionResultCallback = onPermResult
        if (!initialized) {
            initialized = true
            try {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
            } catch (_: Throwable) {}
        }
        refreshState(autoBindIfEnabled = enabled)
    }

    fun setEnabled(enabled: Boolean) {
        wantEnabled = enabled
        if (!enabled) {
            unbindService()
            refreshState(autoBindIfEnabled = false)
        } else {
            refreshState(autoBindIfEnabled = true)
        }
    }

    fun cleanup() {
        unbindService()
        if (initialized) {
            initialized = false
            try {
                Shizuku.removeBinderReceivedListener(binderReceivedListener)
                Shizuku.removeBinderDeadListener(binderDeadListener)
                Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            } catch (_: Throwable) {}
        }
    }

    fun isShizukuAppInstalled(ctx: Context): Boolean {
        return try {
            ctx.packageManager.getPackageInfo(SHIZUKU_MANAGER_PKG, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun openShizukuApp(ctx: Context): Boolean {
        return try {
            val launch = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_MANAGER_PKG)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launch != null) {
                ctx.startActivity(launch)
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun refreshState(autoBindIfEnabled: Boolean = wantEnabled) {
        val ctx = appContext ?: return
        try {
            val binderAlive = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
            if (!binderAlive) {
                remoteBinder = null
                shizukuUid = -1
                state = if (isShizukuAppInstalled(ctx)) {
                    ShizukuConnectionState.NotRunning
                } else {
                    ShizukuConnectionState.NotInstalled
                }
                return
            }

            if (Shizuku.isPreV11()) {
                state = ShizukuConnectionState.NotRunning
                return
            }

            val granted = try {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } catch (_: Throwable) {
                false
            }
            if (!granted) {
                remoteBinder = null
                shizukuUid = -1
                state = ShizukuConnectionState.PermissionRequired
                return
            }

            val uid = try { Shizuku.getUid() } catch (_: Throwable) { -1 }
            shizukuUid = uid

            val curBinder = remoteBinder
            if (curBinder != null && curBinder.isBinderAlive) {
                state = if (uid == 0) ShizukuConnectionState.ConnectedRoot else ShizukuConnectionState.ConnectedShell
            } else if (autoBindIfEnabled) {
                state = ShizukuConnectionState.Connecting
                bindService(ctx)
            } else {
                state = if (uid == 0) ShizukuConnectionState.ConnectedRoot else ShizukuConnectionState.ConnectedShell
            }
        } catch (_: Throwable) {
            state = ShizukuConnectionState.NotRunning
        }
    }

    fun requestPermission(ctx: Context): String? {
        appContext = ctx.applicationContext
        return try {
            if (!Shizuku.pingBinder()) {
                refreshState(autoBindIfEnabled = false)
                if (isShizukuAppInstalled(ctx)) {
                    openShizukuApp(ctx)
                    "Start Shizuku first, then return"
                } else {
                    "Install Shizuku first to enable root access"
                }
            } else if (Shizuku.isPreV11()) {
                "Update Shizuku to v11 or newer"
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refreshState(autoBindIfEnabled = true)
                null
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                openShizukuApp(ctx)
                "Authorize Glimpse inside Shizuku"
            } else {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
                null
            }
        } catch (_: Throwable) {
            "Could not request Shizuku permission"
        }
    }

    private fun bindService(ctx: Context) {
        try {
            Shizuku.bindUserService(buildServiceArgs(ctx), serviceConnection)
        } catch (_: Throwable) {
            state = ShizukuConnectionState.NotRunning
        }
    }

    private fun unbindService() {
        val ctx = appContext ?: return
        try {
            if (Shizuku.pingBinder()) {
                Shizuku.unbindUserService(buildServiceArgs(ctx), serviceConnection, true)
            }
        } catch (_: Throwable) {}
        remoteBinder = null
    }

    private fun queryRemoteUid(binder: IBinder?): Int {
        if (binder == null || !binder.isBinderAlive) return -1
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
            binder.transact(ShizukuFileService.TX_PING, data, reply, 0)
            reply.readException()
            reply.readInt()
        } catch (_: Throwable) {
            try { Shizuku.getUid() } catch (_: Throwable) { -1 }
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private inline fun <T> withBinder(defaultVal: T, block: (IBinder) -> T): T {
        val b = remoteBinder
        if (b == null || !b.isBinderAlive) return defaultVal
        return try {
            block(b)
        } catch (_: Throwable) {
            defaultVal
        }
    }

    suspend fun listDirectory(absPath: String, pathSegments: List<String>, showHidden: Boolean): List<FileItem>? =
        withContext(Dispatchers.IO) {
            withBinder<List<FileItem>?>(null) { binder ->
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
                    data.writeString(absPath)
                    data.writeInt(if (showHidden) 1 else 0)
                    binder.transact(ShizukuFileService.TX_LIST_DIR, data, reply, 0)
                    reply.readException()
                    val jsonStr = reply.readString() ?: return@withBinder emptyList()
                    val arr = JSONArray(jsonStr)
                    val out = ArrayList<FileItem>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        out.add(
                            FileItem(
                                name = o.optString("n"),
                                pathSegments = pathSegments,
                                isDir = o.optBoolean("d", false),
                                size = o.optLong("s", 0L),
                                modifiedMs = o.optLong("m", 0L),
                                itemCount = o.optInt("c", 0)
                            )
                        )
                    }
                    out
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
        }

    suspend fun computeDirSize(absPath: String): Long = withContext(Dispatchers.IO) {
        withBinder(0L) { binder ->
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
                data.writeString(absPath)
                binder.transact(ShizukuFileService.TX_DIR_SIZE, data, reply, 0)
                reply.readException()
                reply.readLong()
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    suspend fun createDir(absPath: String): Boolean = withContext(Dispatchers.IO) {
        execBoolTx(ShizukuFileService.TX_CREATE_DIR, absPath)
    }

    suspend fun createFile(absPath: String): Boolean = withContext(Dispatchers.IO) {
        execBoolTx(ShizukuFileService.TX_CREATE_FILE, absPath)
    }

    suspend fun deletePath(absPath: String): Boolean = withContext(Dispatchers.IO) {
        execBoolTx(ShizukuFileService.TX_DELETE, absPath)
    }

    fun existsSync(absPath: String): Boolean = execBoolTx(ShizukuFileService.TX_EXISTS, absPath)

    private fun execBoolTx(txCode: Int, arg: String): Boolean {
        return withBinder(false) { binder ->
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
                data.writeString(arg)
                binder.transact(txCode, data, reply, 0)
                reply.readException()
                reply.readInt() != 0
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    suspend fun rename(srcAbs: String, dstAbs: String): Boolean = withContext(Dispatchers.IO) {
        withBinder(false) { binder ->
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
                data.writeString(srcAbs)
                data.writeString(dstAbs)
                binder.transact(ShizukuFileService.TX_RENAME, data, reply, 0)
                reply.readException()
                reply.readInt() != 0
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    suspend fun transfer(srcAbs: String, dstAbs: String, isMove: Boolean): Boolean = withContext(Dispatchers.IO) {
        withBinder(false) { binder ->
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
                data.writeString(srcAbs)
                data.writeString(dstAbs)
                data.writeInt(if (isMove) 1 else 0)
                binder.transact(ShizukuFileService.TX_TRANSFER, data, reply, 0)
                reply.readException()
                reply.readInt() != 0
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    suspend fun stageFileToCache(ctx: Context, absPath: String, fileName: String): File? = withContext(Dispatchers.IO) {
        withBinder<File?>(null) { binder ->
            val lenData = Parcel.obtain()
            val lenReply = Parcel.obtain()
            val totalLen = try {
                lenData.writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
                lenData.writeString(absPath)
                binder.transact(ShizukuFileService.TX_FILE_LENGTH, lenData, lenReply, 0)
                lenReply.readException()
                lenReply.readLong()
            } finally {
                lenData.recycle()
                lenReply.recycle()
            }
            if (totalLen < 0L || totalLen > 128L * 1024L * 1024L) return@withBinder null

            val stageDir = File(ctx.cacheDir, "shizuku_stage").apply { mkdirs() }
            // Keep cache tidy (max 8 staged files)
            stageDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(7)?.forEach {
                try { it.delete() } catch (_: Throwable) {}
            }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val outFile = File(stageDir, "${Math.abs(absPath.hashCode())}_$safeName")

            FileOutputStream(outFile).use { fos ->
                var offset = 0L
                val chunkSize = 192 * 1024
                while (offset < totalLen) {
                    val data = Parcel.obtain()
                    val reply = Parcel.obtain()
                    val chunk = try {
                        data.writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
                        data.writeString(absPath)
                        data.writeLong(offset)
                        data.writeInt(chunkSize)
                        binder.transact(ShizukuFileService.TX_READ_CHUNK, data, reply, 0)
                        reply.readException()
                        reply.createByteArray()
                    } finally {
                        data.recycle()
                        reply.recycle()
                    }
                    if (chunk == null || chunk.isEmpty()) break
                    fos.write(chunk)
                    offset += chunk.size
                }
                fos.flush()
            }
            if (outFile.isFile) outFile else null
        }
    }
}

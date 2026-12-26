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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Method
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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
    private const val BIND_TIMEOUT_MS = 4500L
    private const val SHELL_TIMEOUT_MS = 12000L
    private const val MAX_STAGE_BYTES = 128L * 1024L * 1024L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var appContext: Context? = null
    private var initialized = false
    private var wantEnabled = false

    @Volatile
    private var remoteBinder: IBinder? = null

    @Volatile
    private var isBinding = false

    @Volatile
    private var shellFallbackActive = false

    @Volatile
    private var bindAttemptId = 0

    @Volatile
    private var newProcessMethod: Method? = null

    @Volatile
    private var newProcessLookupDone = false

    var state by mutableStateOf(ShizukuConnectionState.NotRunning)
        private set

    var shizukuUid by mutableStateOf(-1)
        private set

    var usingShellFallback by mutableStateOf(false)
        private set

    private val hasLiveBinder: Boolean
        get() = remoteBinder?.isBinderAlive == true

    private val hasAliveShizuku: Boolean
        get() = try { Shizuku.pingBinder() } catch (_: Throwable) { false }

    val isConnected: Boolean
        get() = (hasLiveBinder || (shellFallbackActive && hasAliveShizuku)) &&
            (state == ShizukuConnectionState.ConnectedRoot || state == ShizukuConnectionState.ConnectedShell)

    val isRootPrivileged: Boolean
        get() = isConnected && shizukuUid == 0

    private var onPermissionResultCallback: ((Boolean) -> Unit)? = null
    private var onConnectedCallback: (() -> Unit)? = null

    private val bindTimeoutRunnable = Runnable {
        if (!hasLiveBinder && isBinding) {
            onBindTimedOut(bindAttemptId)
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        postMain { refreshState(autoBindIfEnabled = wantEnabled) }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        mainHandler.removeCallbacks(bindTimeoutRunnable)
        isBinding = false
        shellFallbackActive = false
        remoteBinder = null
        postMain {
            usingShellFallback = false
            shizukuUid = -1
            refreshState(autoBindIfEnabled = false)
        }
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { reqCode, grantResult ->
        if (reqCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            postMain {
                if (granted) {
                    refreshState(autoBindIfEnabled = wantEnabled)
                } else {
                    mainHandler.removeCallbacks(bindTimeoutRunnable)
                    isBinding = false
                    shellFallbackActive = false
                    usingShellFallback = false
                    refreshState(autoBindIfEnabled = false)
                }
                onPermissionResultCallback?.invoke(granted)
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            mainHandler.removeCallbacks(bindTimeoutRunnable)
            isBinding = false
            if (service == null || !service.isBinderAlive) {
                remoteBinder = null
                activateShellFallbackIfPossible()
                return
            }
            remoteBinder = service
            shellFallbackActive = false
            val attempt = bindAttemptId
            ioExecutor.execute {
                val uid = queryRemoteUid(service)
                postMain {
                    if (attempt != bindAttemptId && remoteBinder !== service) return@postMain
                    usingShellFallback = false
                    shizukuUid = uid
                    state = if (uid == 0) {
                        ShizukuConnectionState.ConnectedRoot
                    } else {
                        ShizukuConnectionState.ConnectedShell
                    }
                    onConnectedCallback?.invoke()
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            mainHandler.removeCallbacks(bindTimeoutRunnable)
            isBinding = false
            remoteBinder = null
            postMain {
                if (wantEnabled && shellFallbackActive && hasAliveShizuku) {
                    state = if (shizukuUid == 0) {
                        ShizukuConnectionState.ConnectedRoot
                    } else {
                        ShizukuConnectionState.ConnectedShell
                    }
                } else {
                    shizukuUid = -1
                    refreshState(autoBindIfEnabled = false)
                }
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

    private fun getAppVersionCode(ctx: Context): Int {
        return try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pi.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode
            }
        } catch (_: Throwable) {
            1
        }
    }

    private fun buildServiceArgs(ctx: Context): Shizuku.UserServiceArgs {
        return Shizuku.UserServiceArgs(
            ComponentName(ctx.packageName, ShizukuFileService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("root_fs")
            .debuggable(false)
            .version(getAppVersionCode(ctx))
            .tag("glimpse_root_fs")
    }

    fun init(
        ctx: Context,
        enabled: Boolean,
        onPermResult: (Boolean) -> Unit,
        onConnected: (() -> Unit)? = null
    ) {
        appContext = ctx.applicationContext
        wantEnabled = enabled
        onPermissionResultCallback = onPermResult
        onConnectedCallback = onConnected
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
            mainHandler.removeCallbacks(bindTimeoutRunnable)
            isBinding = false
            shellFallbackActive = false
            usingShellFallback = false
            unbindService()
            refreshState(autoBindIfEnabled = false)
        } else {
            refreshState(autoBindIfEnabled = true)
        }
    }

    fun retryConnection() {
        val ctx = appContext ?: return
        mainHandler.removeCallbacks(bindTimeoutRunnable)
        isBinding = false
        shellFallbackActive = false
        usingShellFallback = false
        unbindService()
        refreshState(autoBindIfEnabled = wantEnabled)
        if (wantEnabled && state == ShizukuConnectionState.PermissionRequired) {
            requestPermission(ctx)
        }
    }

    fun cleanup() {
        mainHandler.removeCallbacks(bindTimeoutRunnable)
        isBinding = false
        shellFallbackActive = false
        usingShellFallback = false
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
            val binderAlive = hasAliveShizuku
            if (!binderAlive) {
                mainHandler.removeCallbacks(bindTimeoutRunnable)
                isBinding = false
                shellFallbackActive = false
                usingShellFallback = false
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
                mainHandler.removeCallbacks(bindTimeoutRunnable)
                isBinding = false
                shellFallbackActive = false
                usingShellFallback = false
                state = ShizukuConnectionState.NotRunning
                return
            }

            val granted = try {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } catch (_: Throwable) {
                false
            }
            if (!granted) {
                mainHandler.removeCallbacks(bindTimeoutRunnable)
                isBinding = false
                shellFallbackActive = false
                usingShellFallback = false
                remoteBinder = null
                shizukuUid = -1
                state = ShizukuConnectionState.PermissionRequired
                return
            }

            val uid = try { Shizuku.getUid() } catch (_: Throwable) { -1 }

            if (hasLiveBinder || shellFallbackActive) {
                if (shizukuUid < 0) shizukuUid = uid
                state = if (shizukuUid == 0) {
                    ShizukuConnectionState.ConnectedRoot
                } else {
                    ShizukuConnectionState.ConnectedShell
                }
            } else if (autoBindIfEnabled && wantEnabled) {
                shizukuUid = uid
                if (!isBinding) {
                    state = ShizukuConnectionState.Connecting
                    bindService(ctx)
                } else {
                    state = ShizukuConnectionState.Connecting
                }
            } else {
                // Permission is granted, but no UserService or shell fallback is bound yet.
                shizukuUid = uid
                state = ShizukuConnectionState.NotRunning
            }
        } catch (_: Throwable) {
            isBinding = false
            state = ShizukuConnectionState.NotRunning
        }
    }

    fun requestPermission(ctx: Context): String? {
        appContext = ctx.applicationContext
        return try {
            if (!hasAliveShizuku) {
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
                if (!isConnected && !isBinding) {
                    refreshState(autoBindIfEnabled = true)
                }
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
        if (isBinding || hasLiveBinder) return
        isBinding = true
        val attempt = ++bindAttemptId
        mainHandler.removeCallbacks(bindTimeoutRunnable)
        mainHandler.postDelayed(bindTimeoutRunnable, BIND_TIMEOUT_MS)
        try {
            Shizuku.bindUserService(buildServiceArgs(ctx), serviceConnection)
        } catch (_: Throwable) {
            mainHandler.removeCallbacks(bindTimeoutRunnable)
            if (attempt == bindAttemptId) {
                isBinding = false
                activateShellFallbackIfPossible()
            }
        }
    }

    private fun onBindTimedOut(attempt: Int) {
        if (attempt != bindAttemptId || hasLiveBinder) return
        isBinding = false
        // Clear any stale Shizuku UserService record (some Shizuku 13.6/OEM ROMs crash in ServiceStarter).
        unbindService()
        activateShellFallbackIfPossible()
    }

    private fun activateShellFallbackIfPossible() {
        if (!wantEnabled || !hasAliveShizuku) {
            postMain {
                shellFallbackActive = false
                usingShellFallback = false
                state = ShizukuConnectionState.NotRunning
            }
            return
        }
        val attempt = bindAttemptId
        ioExecutor.execute {
            val res = execShell(arrayOf("sh", "-c", "id -u"), timeoutMs = 4000L)
            val parsedUid = res?.stdout?.trim()?.toIntOrNull()
            val ok = res != null && res.exitCode == 0 && parsedUid != null
            postMain {
                if (attempt != bindAttemptId || hasLiveBinder) return@postMain
                if (ok && wantEnabled) {
                    shellFallbackActive = true
                    usingShellFallback = true
                    shizukuUid = parsedUid ?: -1
                    state = if (shizukuUid == 0) {
                        ShizukuConnectionState.ConnectedRoot
                    } else {
                        ShizukuConnectionState.ConnectedShell
                    }
                    onConnectedCallback?.invoke()
                } else {
                    shellFallbackActive = false
                    usingShellFallback = false
                    state = ShizukuConnectionState.NotRunning
                }
            }
        }
    }

    private fun unbindService() {
        val ctx = appContext ?: return
        try {
            if (hasAliveShizuku) {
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

    private data class ShellResult(val exitCode: Int, val stdout: String)

    private fun resolveNewProcessMethod(): Method? {
        if (newProcessLookupDone) return newProcessMethod
        newProcessLookupDone = true
        newProcessMethod = try {
            val m = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            m.isAccessible = true
            m
        } catch (_: Throwable) {
            null
        }
        return newProcessMethod
    }

    private fun startShellProcess(cmd: Array<String>): Process? {
        if (!hasAliveShizuku) return null
        val m = resolveNewProcessMethod() ?: return null
        return try {
            m.invoke(null, cmd, null, null) as? Process
        } catch (_: Throwable) {
            null
        }
    }

    private fun waitProcess(proc: Process, timeoutMs: Long): Int {
        return try {
            val wft = proc.javaClass.getMethod("waitForTimeout", Long::class.javaPrimitiveType, TimeUnit::class.java)
            val finished = wft.invoke(proc, timeoutMs, TimeUnit.MILLISECONDS) as? Boolean ?: false
            if (finished) {
                try { proc.exitValue() } catch (_: Throwable) { -1 }
            } else {
                try { proc.destroy() } catch (_: Throwable) {}
                -1
            }
        } catch (_: Throwable) {
            try { proc.waitFor() } catch (_: Throwable) { -1 }
        }
    }

    private fun execShell(cmd: Array<String>, timeoutMs: Long = SHELL_TIMEOUT_MS): ShellResult? {
        val proc = startShellProcess(cmd) ?: return null
        val outBuf = ByteArrayOutputStream()
        val outThread = Thread {
            try {
                proc.inputStream.use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (outBuf.size() < 4 * 1024 * 1024) {
                            outBuf.write(buf, 0, n)
                        }
                    }
                }
            } catch (_: Throwable) {}
        }
        val errThread = Thread {
            try {
                proc.errorStream.use { err ->
                    val buf = ByteArray(4096)
                    while (err.read(buf) > 0) {
                        // Drain stderr so the remote process cannot block on a full pipe.
                    }
                }
            } catch (_: Throwable) {}
        }
        return try {
            outThread.start()
            errThread.start()
            val exitCode = waitProcess(proc, timeoutMs)
            outThread.join(1000L)
            errThread.join(500L)
            ShellResult(exitCode, outBuf.toString(Charsets.UTF_8.name()))
        } catch (_: Throwable) {
            null
        } finally {
            try { proc.destroy() } catch (_: Throwable) {}
        }
    }

    private fun parseLsLongOutput(
        output: String,
        absPath: String,
        pathSegments: List<String>,
        showHidden: Boolean
    ): List<FileItem> {
        val out = ArrayList<FileItem>()
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val lineRegex = Regex(
            """^([\-dlcbps])[rwxstST\-+.]+\s+\d+\s+\S+\s+\S+\s+(?:\d+,\s*\d+\s+|\d+\s+)?(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2})\s+(.+)$"""
        )
        val sizeLineRegex = Regex(
            """^([\-dlcbps])[rwxstST\-+.]+\s+\d+\s+\S+\s+\S+\s+(\d+)\s+(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2})\s+(.+)$"""
        )
        val lines = output.lineSequence()
        for (rawLine in lines) {
            val line = rawLine.trimEnd('\r')
            if (line.isEmpty() || line.startsWith("total ")) continue
            val mSize = sizeLineRegex.matchEntire(line)
            val mAny = mSize ?: lineRegex.matchEntire(line) ?: continue
            val typeChar = mAny.groupValues[1]
            val sizeVal = if (mSize != null) mSize.groupValues[2].toLongOrNull() ?: 0L else 0L
            val dateStr = if (mSize != null) mSize.groupValues[3] else mAny.groupValues[2]
            val rawName = if (mSize != null) mSize.groupValues[4] else mAny.groupValues[3]
            val name = if (typeChar == "l" && rawName.contains(" -> ")) {
                rawName.substringBefore(" -> ")
            } else {
                rawName
            }
            if (name == "." || name == ".." || name.isEmpty()) continue
            if (!showHidden && name.startsWith(".")) continue
            val isDir = typeChar == "d" || (typeChar == "l" && isSymlinkToDir(absPath, name))
            val modMs = try { sdf.parse(dateStr)?.time ?: 0L } catch (_: Throwable) { 0L }
            out.add(
                FileItem(
                    name = name,
                    pathSegments = pathSegments,
                    isDir = isDir,
                    size = if (isDir) 0L else sizeVal,
                    modifiedMs = modMs,
                    itemCount = 0
                )
            )
            if (out.size >= 3500) break
        }
        return out
    }

    private fun isSymlinkToDir(parentAbs: String, name: String): Boolean {
        val full = if (parentAbs == "/") "/$name" else "$parentAbs/$name"
        return try {
            File(full).isDirectory
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun listDirectory(absPath: String, pathSegments: List<String>, showHidden: Boolean): List<FileItem>? =
        withContext(Dispatchers.IO) {
            if (hasLiveBinder) {
                return@withContext withBinder<List<FileItem>?>(null) { binder ->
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
            if (shellFallbackActive && hasAliveShizuku) {
                val flags = if (showHidden) "-lnA" else "-ln"
                val res = execShell(arrayOf("ls", flags, "--", absPath))
                if (res != null && res.exitCode == 0) {
                    return@withContext parseLsLongOutput(res.stdout, absPath, pathSegments, showHidden)
                }
                // Retry without "--" for older toybox builds that reject it with ls.
                val res2 = execShell(arrayOf("ls", flags, absPath))
                if (res2 != null && res2.exitCode == 0) {
                    return@withContext parseLsLongOutput(res2.stdout, absPath, pathSegments, showHidden)
                }
            }
            null
        }

    suspend fun computeDirSize(absPath: String): Long = withContext(Dispatchers.IO) {
        if (hasLiveBinder) {
            return@withContext withBinder(0L) { binder ->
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
        if (shellFallbackActive && hasAliveShizuku) {
            val res = execShell(arrayOf("du", "-sk", absPath), timeoutMs = 6000L)
            val kb = res?.stdout?.trim()?.substringBefore('\t')?.substringBefore(' ')?.toLongOrNull()
            if (res != null && res.exitCode == 0 && kb != null) {
                return@withContext kb * 1024L
            }
        }
        0L
    }

    suspend fun createDir(absPath: String): Boolean = withContext(Dispatchers.IO) {
        if (hasLiveBinder) {
            return@withContext execBoolTx(ShizukuFileService.TX_CREATE_DIR, absPath)
        }
        if (shellFallbackActive && hasAliveShizuku) {
            return@withContext execShell(arrayOf("sh", "-c", "mkdir -p -- \"\$1\"", "_", absPath))?.exitCode == 0
        }
        false
    }

    suspend fun createFile(absPath: String): Boolean = withContext(Dispatchers.IO) {
        if (hasLiveBinder) {
            return@withContext execBoolTx(ShizukuFileService.TX_CREATE_FILE, absPath)
        }
        if (shellFallbackActive && hasAliveShizuku) {
            return@withContext execShell(arrayOf("sh", "-c", "touch -- \"\$1\"", "_", absPath))?.exitCode == 0
        }
        false
    }

    suspend fun deletePath(absPath: String): Boolean = withContext(Dispatchers.IO) {
        if (hasLiveBinder) {
            return@withContext execBoolTx(ShizukuFileService.TX_DELETE, absPath)
        }
        if (shellFallbackActive && hasAliveShizuku) {
            return@withContext execShell(arrayOf("sh", "-c", "rm -rf -- \"\$1\"", "_", absPath))?.exitCode == 0
        }
        false
    }

    fun existsSync(absPath: String): Boolean {
        if (hasLiveBinder) {
            return execBoolTx(ShizukuFileService.TX_EXISTS, absPath)
        }
        if (shellFallbackActive && hasAliveShizuku) {
            return execShell(arrayOf("sh", "-c", "test -e \"\$1\"", "_", absPath), timeoutMs = 4000L)?.exitCode == 0
        }
        return false
    }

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
        if (hasLiveBinder) {
            return@withContext withBinder(false) { binder ->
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
        if (shellFallbackActive && hasAliveShizuku) {
            return@withContext execShell(arrayOf("sh", "-c", "mv -- \"\$1\" \"\$2\"", "_", srcAbs, dstAbs))?.exitCode == 0
        }
        false
    }

    suspend fun transfer(srcAbs: String, dstAbs: String, isMove: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (hasLiveBinder) {
            return@withContext withBinder(false) { binder ->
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
        if (shellFallbackActive && hasAliveShizuku) {
            val script = if (isMove) {
                "mkdir -p -- \"\$(dirname \"\$2\")\" && (mv -- \"\$1\" \"\$2\" || (cp -r -- \"\$1\" \"\$2\" && rm -rf -- \"\$1\"))"
            } else {
                "mkdir -p -- \"\$(dirname \"\$2\")\" && cp -r -- \"\$1\" \"\$2\""
            }
            return@withContext execShell(arrayOf("sh", "-c", script, "_", srcAbs, dstAbs), timeoutMs = 60000L)?.exitCode == 0
        }
        false
    }

    suspend fun stageFileToCache(ctx: Context, absPath: String, fileName: String): File? = withContext(Dispatchers.IO) {
        if (hasLiveBinder) {
            return@withContext withBinder<File?>(null) { binder ->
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
                if (totalLen < 0L || totalLen > MAX_STAGE_BYTES) return@withBinder null

                val outFile = prepareStageFile(ctx, absPath, fileName)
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
        if (shellFallbackActive && hasAliveShizuku) {
            val sizeRes = execShell(
                arrayOf("sh", "-c", "test -f \"\$1\" && (stat -c '%s' \"\$1\" 2>/dev/null || wc -c < \"\$1\")", "_", absPath),
                timeoutMs = 4000L
            )
            val totalLen = sizeRes?.stdout?.trim()?.toLongOrNull() ?: return@withContext null
            if (sizeRes.exitCode != 0 || totalLen < 0L || totalLen > MAX_STAGE_BYTES) return@withContext null

            val outFile = prepareStageFile(ctx, absPath, fileName)
            val proc = startShellProcess(arrayOf("sh", "-c", "cat -- \"\$1\"", "_", absPath))
                ?: return@withContext null
            val errThread = Thread {
                try {
                    proc.errorStream.use { err ->
                        val b = ByteArray(4096)
                        while (err.read(b) > 0) {}
                    }
                } catch (_: Throwable) {}
            }
            return@withContext try {
                errThread.start()
                var written = 0L
                FileOutputStream(outFile).use { fos ->
                    proc.inputStream.use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            written += r
                            if (written > MAX_STAGE_BYTES) {
                                try { proc.destroy() } catch (_: Throwable) {}
                                outFile.delete()
                                return@withContext null
                            }
                            fos.write(buf, 0, r)
                        }
                    }
                    fos.flush()
                }
                val code = waitProcess(proc, 30000L)
                errThread.join(500L)
                if (code == 0 && outFile.isFile) outFile else {
                    outFile.delete()
                    null
                }
            } catch (_: Throwable) {
                try { outFile.delete() } catch (_: Throwable) {}
                null
            } finally {
                try { proc.destroy() } catch (_: Throwable) {}
            }
        }
        null
    }

    private fun prepareStageFile(ctx: Context, absPath: String, fileName: String): File {
        val stageDir = File(ctx.cacheDir, "shizuku_stage").apply { mkdirs() }
        stageDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(7)?.forEach {
            try { it.delete() } catch (_: Throwable) {}
        }
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(stageDir, "${Math.abs(absPath.hashCode())}_$safeName")
    }
}

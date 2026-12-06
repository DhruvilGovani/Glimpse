package com.glimpse.files.data

import android.content.Context
import android.os.Binder
import android.os.Parcel
import android.os.Process
import androidx.annotation.Keep
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import kotlin.system.exitProcess

/**
 * Runs inside the Shizuku privileged UserService process (UID 0 when started via Root/Sui,
 * or UID 2000 when started via ADB/Wireless Debugging).
 * Uses direct Binder transactions so no AIDL codegen setup is required.
 */
@Keep
class ShizukuFileService() : Binder() {

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == TX_DESTROY) {
            reply?.writeNoException()
            exitProcess(0)
        }
        return when (code) {
            TX_PING -> {
                data.enforceInterface(DESCRIPTOR)
                reply?.writeNoException()
                reply?.writeInt(Process.myUid())
                true
            }
            TX_LIST_DIR -> {
                data.enforceInterface(DESCRIPTOR)
                val absPath = data.readString().orEmpty()
                val showHidden = data.readInt() != 0
                val resultJson = listDirJson(absPath, showHidden)
                reply?.writeNoException()
                reply?.writeString(resultJson)
                true
            }
            TX_DIR_SIZE -> {
                data.enforceInterface(DESCRIPTOR)
                val absPath = data.readString().orEmpty()
                val size = computeSizeSafe(File(absPath), 0)
                reply?.writeNoException()
                reply?.writeLong(size)
                true
            }
            TX_CREATE_DIR -> {
                data.enforceInterface(DESCRIPTOR)
                val absPath = data.readString().orEmpty()
                val ok = try { File(absPath).mkdirs() } catch (_: Throwable) { false }
                reply?.writeNoException()
                reply?.writeInt(if (ok) 1 else 0)
                true
            }
            TX_CREATE_FILE -> {
                data.enforceInterface(DESCRIPTOR)
                val absPath = data.readString().orEmpty()
                val ok = try { File(absPath).createNewFile() } catch (_: Throwable) { false }
                reply?.writeNoException()
                reply?.writeInt(if (ok) 1 else 0)
                true
            }
            TX_RENAME -> {
                data.enforceInterface(DESCRIPTOR)
                val srcPath = data.readString().orEmpty()
                val dstPath = data.readString().orEmpty()
                val ok = renameSafe(srcPath, dstPath)
                reply?.writeNoException()
                reply?.writeInt(if (ok) 1 else 0)
                true
            }
            TX_TRANSFER -> {
                data.enforceInterface(DESCRIPTOR)
                val srcPath = data.readString().orEmpty()
                val dstPath = data.readString().orEmpty()
                val isMove = data.readInt() != 0
                val ok = transferSafe(srcPath, dstPath, isMove)
                reply?.writeNoException()
                reply?.writeInt(if (ok) 1 else 0)
                true
            }
            TX_DELETE -> {
                data.enforceInterface(DESCRIPTOR)
                val absPath = data.readString().orEmpty()
                val ok = try {
                    val f = File(absPath)
                    if (!f.exists()) true
                    else if (f.isDirectory) f.deleteRecursively()
                    else f.delete()
                } catch (_: Throwable) {
                    false
                }
                reply?.writeNoException()
                reply?.writeInt(if (ok) 1 else 0)
                true
            }
            TX_EXISTS -> {
                data.enforceInterface(DESCRIPTOR)
                val absPath = data.readString().orEmpty()
                val ex = try { File(absPath).exists() } catch (_: Throwable) { false }
                reply?.writeNoException()
                reply?.writeInt(if (ex) 1 else 0)
                true
            }
            TX_READ_CHUNK -> {
                data.enforceInterface(DESCRIPTOR)
                val absPath = data.readString().orEmpty()
                val offset = data.readLong().coerceAtLeast(0L)
                val maxLen = data.readInt().coerceIn(1024, 256 * 1024)
                val chunk = readChunkSafe(absPath, offset, maxLen)
                reply?.writeNoException()
                reply?.writeByteArray(chunk)
                true
            }
            TX_FILE_LENGTH -> {
                data.enforceInterface(DESCRIPTOR)
                val absPath = data.readString().orEmpty()
                val len = try {
                    val f = File(absPath)
                    if (f.isFile) f.length() else -1L
                } catch (_: Throwable) {
                    -1L
                }
                reply?.writeNoException()
                reply?.writeLong(len)
                true
            }
            else -> super.onTransact(code, data, reply, flags)
        }
    }

    private fun listDirJson(absPath: String, showHidden: Boolean): String {
        val arr = JSONArray()
        try {
            val dir = File(absPath)
            val kids = dir.listFiles() ?: return "[]"
            val limit = minOf(kids.size, 3500)
            for (i in 0 until limit) {
                val f = kids[i]
                val name = f.name
                if (!showHidden && name.startsWith(".")) continue
                val isDir = f.isDirectory
                val itemCount = if (isDir && !isVirtualKernelDir(f.absolutePath)) {
                    try { f.list()?.size ?: 0 } catch (_: Throwable) { 0 }
                } else 0
                val obj = JSONObject()
                    .put("n", name)
                    .put("d", isDir)
                    .put("s", if (isDir) 0L else try { f.length() } catch (_: Throwable) { 0L })
                    .put("m", try { f.lastModified() } catch (_: Throwable) { 0L })
                    .put("c", itemCount)
                arr.put(obj)
            }
        } catch (_: Throwable) {}
        return arr.toString()
    }

    private fun isVirtualKernelDir(path: String): Boolean {
        return path == "/proc" || path.startsWith("/proc/") ||
            path == "/sys" || path.startsWith("/sys/") ||
            path == "/dev" || path.startsWith("/dev/")
    }

    private fun computeSizeSafe(f: File, depth: Int): Long {
        if (depth > 8 || isVirtualKernelDir(f.absolutePath)) return 0L
        return try {
            if (!f.exists()) 0L
            else if (!f.isDirectory) f.length()
            else {
                val kids = f.listFiles() ?: return 0L
                var total = 0L
                for (k in kids) {
                    total += if (k.isDirectory) computeSizeSafe(k, depth + 1) else k.length()
                }
                total
            }
        } catch (_: Throwable) {
            0L
        }
    }

    private fun renameSafe(srcPath: String, dstPath: String): Boolean {
        return try {
            val src = File(srcPath)
            val dst = File(dstPath)
            if (!src.exists()) return false
            if (src.absolutePath == dst.absolutePath) return true
            if (dst.exists()) {
                if (src.name.equals(dst.name, ignoreCase = true) && src.parent == dst.parent) {
                    val tmp = File(src.parentFile, ".glimpse_ren_${System.currentTimeMillis()}_${dst.name}")
                    src.renameTo(tmp) && tmp.renameTo(dst)
                } else {
                    false
                }
            } else {
                src.renameTo(dst)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun transferSafe(srcPath: String, dstPath: String, isMove: Boolean): Boolean {
        return try {
            val src = File(srcPath)
            val dst = File(dstPath)
            if (!src.exists()) return false
            dst.parentFile?.mkdirs()
            if (isMove) {
                if (src.renameTo(dst)) return true
                src.copyRecursively(dst, overwrite = true) && src.deleteRecursively()
            } else {
                src.copyRecursively(dst, overwrite = true)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun readChunkSafe(absPath: String, offset: Long, maxLen: Int): ByteArray? {
        return try {
            val f = File(absPath)
            if (!f.isFile) return null
            RandomAccessFile(f, "r").use { raf ->
                if (offset >= raf.length()) return ByteArray(0)
                raf.seek(offset)
                val toRead = minOf(maxLen.toLong(), raf.length() - offset).toInt()
                val buf = ByteArray(toRead)
                var total = 0
                while (total < toRead) {
                    val r = raf.read(buf, total, toRead - total)
                    if (r <= 0) break
                    total += r
                }
                if (total == buf.size) buf else buf.copyOf(total)
            }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        const val DESCRIPTOR = "com.glimpse.files.data.IShizukuFileService"
        const val TX_DESTROY = 16777115
        const val TX_PING = FIRST_CALL_TRANSACTION + 1
        const val TX_LIST_DIR = FIRST_CALL_TRANSACTION + 2
        const val TX_DIR_SIZE = FIRST_CALL_TRANSACTION + 3
        const val TX_CREATE_DIR = FIRST_CALL_TRANSACTION + 4
        const val TX_CREATE_FILE = FIRST_CALL_TRANSACTION + 5
        const val TX_RENAME = FIRST_CALL_TRANSACTION + 6
        const val TX_TRANSFER = FIRST_CALL_TRANSACTION + 7
        const val TX_DELETE = FIRST_CALL_TRANSACTION + 8
        const val TX_EXISTS = FIRST_CALL_TRANSACTION + 9
        const val TX_READ_CHUNK = FIRST_CALL_TRANSACTION + 10
        const val TX_FILE_LENGTH = FIRST_CALL_TRANSACTION + 11
    }
}

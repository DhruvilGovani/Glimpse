package com.glimpse.files.data

import net.sf.sevenzipjbinding.ExtractAskMode
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.IArchiveExtractCallback
import net.sf.sevenzipjbinding.IArchiveOpenCallback
import net.sf.sevenzipjbinding.ICryptoGetTextPassword
import net.sf.sevenzipjbinding.IInArchive
import net.sf.sevenzipjbinding.IOutCreateArchive
import net.sf.sevenzipjbinding.IOutCreateCallback
import net.sf.sevenzipjbinding.IOutFeatureSetEncryptHeader
import net.sf.sevenzipjbinding.IOutFeatureSetLevel
import net.sf.sevenzipjbinding.IOutFeatureSetMultithreading
import net.sf.sevenzipjbinding.IOutItem7z
import net.sf.sevenzipjbinding.IOutItemBase
import net.sf.sevenzipjbinding.IOutItemZip
import net.sf.sevenzipjbinding.ISequentialInStream
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.PropID
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.SevenZipException
import net.sf.sevenzipjbinding.impl.OutItemFactory
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import net.sf.sevenzipjbinding.impl.RandomAccessFileOutStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

sealed interface ArchiveListResult {
    data class Success(val entries: List<ZipEntryItem>) : ArchiveListResult
    data class PasswordRequired(val wrongPassword: Boolean) : ArchiveListResult
    data class Error(val message: String) : ArchiveListResult
}

sealed interface ArchiveOpResult {
    data class Success(val outputName: String) : ArchiveOpResult
    data class PasswordRequired(val wrongPassword: Boolean) : ArchiveOpResult
    data object Cancelled : ArchiveOpResult
    data class Error(val message: String) : ArchiveOpResult
}

object ArchiveEngine {
    private const val CANCEL_TOKEN = "__GLIMPSE_ARCHIVE_CANCELLED__"
    private const val NEED_PASS_TOKEN = "__GLIMPSE_ARCHIVE_PASSWORD_REQUIRED__"

    private data class SourceEntry(
        val file: File,
        val relPath: String,
        val isDir: Boolean,
        val size: Long
    )

    val SUPPORTED_ARCHIVE_EXTS = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "tbz2", "txz")

    private fun Throwable.containsToken(token: String): Boolean {
        var cur: Throwable? = this
        var depth = 0
        while (cur != null && depth < 10) {
            if (cur.message?.contains(token) == true) return true
            cur = cur.cause
            depth++
        }
        return false
    }

    private fun Throwable.looksLikePasswordError(): Boolean {
        var cur: Throwable? = this
        var depth = 0
        while (cur != null && depth < 10) {
            val msg = cur.message?.lowercase().orEmpty()
            if (msg.contains("password") || msg.contains("encrypted") || msg.contains("wrong_password")) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    private fun normalizeArchivePath(raw: String): String =
        raw.replace('\\', '/').trimStart('/').trimEnd('/')

    private fun collectEntries(sources: List<File>, skipCanonicalPath: String): List<SourceEntry> {
        val out = ArrayList<SourceEntry>()
        fun walk(f: File, rel: String) {
            if (f.canonicalPath == skipCanonicalPath) return
            if (f.isDirectory) {
                out.add(SourceEntry(f, rel, isDir = true, size = 0L))
                val children = f.listFiles()?.sortedBy { it.name.lowercase() }.orEmpty()
                for (child in children) {
                    walk(child, "$rel/${child.name}")
                }
            } else if (f.isFile) {
                out.add(SourceEntry(f, rel, isDir = false, size = f.length().coerceAtLeast(0L)))
            }
        }
        for (src in sources) {
            if (src.exists()) walk(src, src.name)
        }
        return out
    }

    fun listEntries(archiveFile: File, password: String? = null): ArchiveListResult {
        if (!archiveFile.isFile) return ArchiveListResult.Error("Archive not found")
        var raf: RandomAccessFile? = null
        var inArchive: IInArchive? = null
        var passwordRequested = false
        try {
            raf = RandomAccessFile(archiveFile, "r")
            val inStream = RandomAccessFileInStream(raf)
            val openCb = object : IArchiveOpenCallback, ICryptoGetTextPassword {
                override fun setTotal(files: Long?, bytes: Long?) {}
                override fun setCompleted(files: Long?, bytes: Long?) {}
                override fun cryptoGetTextPassword(): String {
                    passwordRequested = true
                    return password ?: throw SevenZipException(NEED_PASS_TOKEN)
                }
            }
            inArchive = SevenZip.openInArchive(null, inStream, openCb)
            val total = inArchive.numberOfItems
            val list = ArrayList<ZipEntryItem>(minOf(total, 5000))
            for (i in 0 until total) {
                val path = inArchive.getStringProperty(i, PropID.PATH)?.takeIf { it.isNotEmpty() } ?: continue
                val isDir = (inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean) ?: false
                val size = (inArchive.getProperty(i, PropID.SIZE) as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                val packed = (inArchive.getProperty(i, PropID.PACKED_SIZE) as? Number)?.toLong() ?: -1L
                val encrypted = (inArchive.getProperty(i, PropID.ENCRYPTED) as? Boolean) ?: false
                list.add(
                    ZipEntryItem(
                        name = normalizeArchivePath(path) + if (isDir) "/" else "",
                        size = size,
                        isDir = isDir,
                        compressedSize = packed,
                        isEncrypted = encrypted
                    )
                )
            }
            return ArchiveListResult.Success(list)
        } catch (t: Throwable) {
            if (t.containsToken(NEED_PASS_TOKEN)) {
                return ArchiveListResult.PasswordRequired(wrongPassword = false)
            }
            if (passwordRequested || t.looksLikePasswordError()) {
                return ArchiveListResult.PasswordRequired(wrongPassword = !password.isNullOrEmpty())
            }
            if (archiveFile.extension.equals("zip", ignoreCase = true) && password.isNullOrEmpty()) {
                return fallbackInspectZip(archiveFile, t)
            }
            return ArchiveListResult.Error(t.message ?: "Unable to read archive")
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }

    fun extract(
        archiveFile: File,
        targetDir: File,
        selectedEntryNames: Set<String>? = null,
        password: String? = null,
        onProgress: (entry: String, completedBytes: Long, totalBytes: Long) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): ArchiveOpResult {
        if (!archiveFile.isFile) return ArchiveOpResult.Error("Archive not found")
        var raf: RandomAccessFile? = null
        var inArchive: IInArchive? = null
        var activeFos: BufferedOutputStream? = null
        var activeFile: File? = null
        var passwordRequested = false
        var failedResult: ExtractOperationResult? = null

        fun closeActiveStream() {
            try {
                activeFos?.flush()
                activeFos?.close()
            } catch (_: Exception) {}
            activeFos = null
        }

        try {
            if (!targetDir.exists()) targetDir.mkdirs()
            val targetCanon = targetDir.canonicalPath + File.separator
            raf = RandomAccessFile(archiveFile, "r")
            val inStream = RandomAccessFileInStream(raf)
            val openCb = object : IArchiveOpenCallback, ICryptoGetTextPassword {
                override fun setTotal(files: Long?, bytes: Long?) {}
                override fun setCompleted(files: Long?, bytes: Long?) {}
                override fun cryptoGetTextPassword(): String {
                    passwordRequested = true
                    return password ?: throw SevenZipException(NEED_PASS_TOKEN)
                }
            }
            inArchive = SevenZip.openInArchive(null, inStream, openCb)

            val itemCount = inArchive.numberOfItems
            val normalizedFilter = selectedEntryNames
                ?.map { normalizeArchivePath(it) }
                ?.filter { it.isNotEmpty() }
                ?.toSet()

            val indicesList = ArrayList<Int>(itemCount)
            var fallbackTotalBytes = 0L
            for (i in 0 until itemCount) {
                val rawPath = inArchive.getStringProperty(i, PropID.PATH)?.takeIf { it.isNotEmpty() } ?: continue
                val normPath = normalizeArchivePath(rawPath)
                if (normPath.isEmpty()) continue
                if (normalizedFilter != null) {
                    val matches = normalizedFilter.any { sel ->
                        normPath == sel || normPath.startsWith("$sel/")
                    }
                    if (!matches) continue
                }
                indicesList.add(i)
                fallbackTotalBytes += (inArchive.getProperty(i, PropID.SIZE) as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
            }

            if (indicesList.isEmpty()) {
                return ArchiveOpResult.Success(targetDir.name)
            }

            val indices = IntArray(indicesList.size) { indicesList[it] }
            var totalBytes = fallbackTotalBytes
            var writtenBytes = 0L
            var completedBytes = 0L
            var currentEntryName = ""
            var lastReportMs = 0L

            fun report(force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (force || now - lastReportMs >= 80L) {
                    lastReportMs = now
                    val progress = maxOf(completedBytes, writtenBytes)
                    val safeTotal = maxOf(totalBytes, progress)
                    onProgress(currentEntryName, progress, safeTotal)
                }
            }

            val extractCb = object : IArchiveExtractCallback, ICryptoGetTextPassword {
                override fun setTotal(total: Long) {
                    if (total > 0L) totalBytes = total
                    report(force = true)
                }

                override fun setCompleted(complete: Long) {
                    if (isCancelled()) throw SevenZipException(CANCEL_TOKEN)
                    if (complete > 0L) completedBytes = maxOf(completedBytes, complete)
                    report()
                }

                override fun prepareOperation(extractAskMode: ExtractAskMode) {
                    if (isCancelled()) throw SevenZipException(CANCEL_TOKEN)
                }

                override fun getStream(index: Int, extractAskMode: ExtractAskMode): ISequentialOutStream? {
                    closeActiveStream()
                    if (isCancelled()) throw SevenZipException(CANCEL_TOKEN)
                    if (extractAskMode != ExtractAskMode.EXTRACT) return null

                    val rawPath = inArchive.getStringProperty(index, PropID.PATH)?.takeIf { it.isNotEmpty() } ?: return null
                    val normPath = normalizeArchivePath(rawPath)
                    if (normPath.isEmpty()) return null
                    val isDir = (inArchive.getProperty(index, PropID.IS_FOLDER) as? Boolean) ?: false

                    val outF = File(targetDir, normPath)
                    if (!outF.canonicalPath.startsWith(targetCanon) && outF.canonicalPath != targetDir.canonicalPath) {
                        throw SecurityException("Invalid archive entry path")
                    }

                    currentEntryName = outF.name
                    report(force = true)

                    if (isDir) {
                        outF.mkdirs()
                        return null
                    }
                    outF.parentFile?.mkdirs()
                    activeFile = outF
                    val bos = BufferedOutputStream(FileOutputStream(outF), 65536)
                    activeFos = bos
                    return object : ISequentialOutStream {
                        override fun write(data: ByteArray): Int {
                            if (isCancelled()) throw SevenZipException(CANCEL_TOKEN)
                            bos.write(data)
                            writtenBytes += data.size.toLong()
                            report()
                            return data.size
                        }
                    }
                }

                override fun setOperationResult(extractOperationResult: ExtractOperationResult) {
                    closeActiveStream()
                    val finishedFile = activeFile
                    activeFile = null
                    if (extractOperationResult != ExtractOperationResult.OK) {
                        failedResult = extractOperationResult
                        if (finishedFile != null && finishedFile.length() == 0L) {
                            try { finishedFile.delete() } catch (_: Exception) {}
                        }
                    }
                }

                override fun cryptoGetTextPassword(): String {
                    passwordRequested = true
                    return password ?: throw SevenZipException(NEED_PASS_TOKEN)
                }
            }

            inArchive.extract(indices, false, extractCb)
            closeActiveStream()

            if (isCancelled()) return ArchiveOpResult.Cancelled

            val errRes = failedResult
            if (errRes != null) {
                val resName = errRes.name.uppercase()
                if (passwordRequested || resName.contains("PASSWORD") || resName.contains("DATA")) {
                    return ArchiveOpResult.PasswordRequired(wrongPassword = !password.isNullOrEmpty())
                }
                return ArchiveOpResult.Error("Extraction failed (${errRes.name})")
            }

            onProgress("", totalBytes, totalBytes)
            return ArchiveOpResult.Success(targetDir.name)
        } catch (t: Throwable) {
            closeActiveStream()
            if (isCancelled() || t.containsToken(CANCEL_TOKEN)) {
                return ArchiveOpResult.Cancelled
            }
            if (t.containsToken(NEED_PASS_TOKEN)) {
                return ArchiveOpResult.PasswordRequired(wrongPassword = false)
            }
            if (passwordRequested || t.looksLikePasswordError()) {
                return ArchiveOpResult.PasswordRequired(wrongPassword = !password.isNullOrEmpty())
            }
            if (archiveFile.extension.equals("zip", ignoreCase = true) &&
                password.isNullOrEmpty() &&
                selectedEntryNames == null
            ) {
                return fallbackExtractZip(archiveFile, targetDir, onProgress, isCancelled, t)
            }
            return ArchiveOpResult.Error(t.message ?: "Extraction failed")
        } finally {
            closeActiveStream()
            try { inArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }

    fun compress(
        sources: List<File>,
        outFile: File,
        format: ArchiveFormat,
        preset: CompressionPreset,
        storeOnly: Boolean,
        password: String? = null,
        onProgress: (entry: String, completedBytes: Long, totalBytes: Long) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): ArchiveOpResult {
        val level = if (storeOnly) 0 else preset.level
        var raf: RandomAccessFile? = null
        var outArchive: IOutCreateArchive<*>? = null
        val openedStreams = ArrayList<Closeable>()
        var currentEntryStream: Closeable? = null

        fun closeCurrentStream() {
            try { currentEntryStream?.close() } catch (_: Exception) {}
            currentEntryStream = null
        }

        try {
            outFile.parentFile?.mkdirs()
            val entries = collectEntries(sources, outFile.canonicalPath)
            val totalBytes = entries.sumOf { it.size }
            val cleanPass = password?.takeIf { it.isNotEmpty() }

            raf = RandomAccessFile(outFile, "rw").apply { setLength(0L) }
            val outStream = RandomAccessFileOutStream(raf)

            val opened = when (format) {
                ArchiveFormat.SevenZ -> SevenZip.openOutArchive7z()
                ArchiveFormat.Zip -> SevenZip.openOutArchiveZip()
            }
            outArchive = opened

            (opened as? IOutFeatureSetLevel)?.setLevel(level)
            (opened as? IOutFeatureSetMultithreading)?.setThreadCount(
                Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
            )
            if (format == ArchiveFormat.SevenZ && cleanPass != null) {
                (opened as? IOutFeatureSetEncryptHeader)?.setHeaderEncryption(true)
            }

            var reportedTotal = totalBytes
            var reportedDone = 0L
            var activeName = ""
            var lastReportMs = 0L

            fun report(force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (force || now - lastReportMs >= 80L) {
                    lastReportMs = now
                    onProgress(activeName, reportedDone.coerceAtMost(maxOf(reportedDone, reportedTotal)), reportedTotal)
                }
            }

            open class BaseCreateCallback<T : IOutItemBase>(
                private val configureItem: (T, SourceEntry) -> Unit
            ) : IOutCreateCallback<T> {
                override fun setTotal(total: Long) {
                    if (total > 0L) reportedTotal = total
                    report(force = true)
                }

                override fun setCompleted(complete: Long) {
                    if (isCancelled()) throw SevenZipException(CANCEL_TOKEN)
                    if (complete > 0L) reportedDone = complete
                    report()
                }

                override fun setOperationResult(operationResultOk: Boolean) {
                    closeCurrentStream()
                }

                override fun getItemInformation(index: Int, outItemFactory: OutItemFactory<T>): T {
                    if (isCancelled()) throw SevenZipException(CANCEL_TOKEN)
                    val entry = entries[index]
                    activeName = entry.file.name
                    report(force = true)
                    val item = outItemFactory.createOutItem()
                    configureItem(item, entry)
                    if (!entry.isDir) {
                        item.setDataSize(entry.size)
                    }
                    return item
                }

                override fun getStream(index: Int): ISequentialInStream? {
                    closeCurrentStream()
                    if (isCancelled()) throw SevenZipException(CANCEL_TOKEN)
                    val entry = entries[index]
                    if (entry.isDir || !entry.file.isFile) return null
                    val bis = BufferedInputStream(FileInputStream(entry.file), 65536)
                    currentEntryStream = bis
                    openedStreams.add(bis)
                    return object : ISequentialInStream {
                        override fun read(data: ByteArray): Int {
                            if (isCancelled()) throw SevenZipException(CANCEL_TOKEN)
                            if (data.isEmpty()) return 0
                            val read = bis.read(data)
                            return if (read <= 0) {
                                closeCurrentStream()
                                0
                            } else {
                                read
                            }
                        }

                        override fun close() {
                            closeCurrentStream()
                        }
                    }
                }
            }

            fun <T : IOutItemBase> runCreate(
                archive: IOutCreateArchive<T>,
                configureItem: (T, SourceEntry) -> Unit
            ) {
                val callback: IOutCreateCallback<T> = if (cleanPass != null) {
                    object : BaseCreateCallback<T>(configureItem), ICryptoGetTextPassword {
                        override fun cryptoGetTextPassword(): String = cleanPass
                    }
                } else {
                    BaseCreateCallback(configureItem)
                }
                archive.createArchive(outStream, entries.size, callback)
            }

            when (opened) {
                is net.sf.sevenzipjbinding.IOutCreateArchive7z -> runCreate(opened) { item: IOutItem7z, entry ->
                    item.setPropertyPath(entry.relPath)
                    item.setPropertyIsDir(entry.isDir)
                    item.setPropertyLastModificationTime(Date(entry.file.lastModified()))
                }
                is net.sf.sevenzipjbinding.IOutCreateArchiveZip -> runCreate(opened) { item: IOutItemZip, entry ->
                    item.setPropertyPath(entry.relPath)
                    item.setPropertyIsDir(entry.isDir)
                    item.setPropertyLastModificationTime(Date(entry.file.lastModified()))
                }
            }
            closeCurrentStream()

            if (isCancelled()) {
                try { outFile.delete() } catch (_: Exception) {}
                return ArchiveOpResult.Cancelled
            }
            onProgress("", reportedTotal, reportedTotal)
            return ArchiveOpResult.Success(outFile.name)
        } catch (t: Throwable) {
            closeCurrentStream()
            val wasCancelled = isCancelled() || t.containsToken(CANCEL_TOKEN)
            if (wasCancelled) {
                try { outFile.delete() } catch (_: Exception) {}
                return ArchiveOpResult.Cancelled
            }
            if (format == ArchiveFormat.Zip && password.isNullOrEmpty()) {
                return fallbackCreateZip(sources, outFile, level, onProgress, isCancelled, t)
            }
            try { outFile.delete() } catch (_: Exception) {}
            return ArchiveOpResult.Error(t.message ?: "Compression failed")
        } finally {
            closeCurrentStream()
            openedStreams.forEach { try { it.close() } catch (_: Exception) {} }
            try { outArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }

    private fun fallbackInspectZip(archiveFile: File, primaryErr: Throwable): ArchiveListResult {
        return try {
            val list = ArrayList<ZipEntryItem>()
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
                var e: ZipEntry? = zis.nextEntry
                var count = 0
                while (e != null && count < 5000) {
                    list.add(
                        ZipEntryItem(
                            name = normalizeArchivePath(e.name) + if (e.isDirectory) "/" else "",
                            size = maxOf(0L, e.size),
                            isDir = e.isDirectory,
                            compressedSize = e.compressedSize,
                            isEncrypted = false
                        )
                    )
                    zis.closeEntry()
                    e = zis.nextEntry
                    count++
                }
            }
            ArchiveListResult.Success(list)
        } catch (_: Throwable) {
            ArchiveListResult.Error(primaryErr.message ?: "Unable to read archive")
        }
    }

    private fun fallbackExtractZip(
        srcFile: File,
        targetDir: File,
        onProgress: (String, Long, Long) -> Unit,
        isCancelled: () -> Boolean,
        primaryErr: Throwable
    ): ArchiveOpResult {
        return try {
            val targetCanon = targetDir.canonicalPath + File.separator
            val buf = ByteArray(32768)
            val total = srcFile.length().coerceAtLeast(1L)
            var done = 0L
            ZipInputStream(BufferedInputStream(FileInputStream(srcFile))).use { zis ->
                var e: ZipEntry? = zis.nextEntry
                while (e != null) {
                    if (isCancelled()) return ArchiveOpResult.Cancelled
                    val norm = normalizeArchivePath(e.name)
                    if (norm.isNotEmpty()) {
                        val outF = File(targetDir, norm)
                        if (!outF.canonicalPath.startsWith(targetCanon) && outF.canonicalPath != targetDir.canonicalPath) {
                            throw SecurityException("Invalid zip entry")
                        }
                        if (e.isDirectory) {
                            outF.mkdirs()
                        } else {
                            outF.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(outF), 32768).use { bos ->
                                var len: Int
                                while (zis.read(buf).also { len = it } > 0) {
                                    if (isCancelled()) return ArchiveOpResult.Cancelled
                                    bos.write(buf, 0, len)
                                    done += len
                                    onProgress(outF.name, done.coerceAtMost(total), total)
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    e = zis.nextEntry
                }
            }
            ArchiveOpResult.Success(targetDir.name)
        } catch (_: Throwable) {
            ArchiveOpResult.Error(primaryErr.message ?: "Extraction failed")
        }
    }

    private fun fallbackCreateZip(
        sources: List<File>,
        outFile: File,
        level: Int,
        onProgress: (String, Long, Long) -> Unit,
        isCancelled: () -> Boolean,
        primaryErr: Throwable
    ): ArchiveOpResult {
        return try {
            val entries = collectEntries(sources, outFile.canonicalPath)
            val total = entries.sumOf { it.size }
            var done = 0L
            val buf = ByteArray(32768)
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile), 32768)).use { zos ->
                zos.setLevel(level)
                for (entry in entries) {
                    if (isCancelled()) {
                        try { outFile.delete() } catch (_: Exception) {}
                        return ArchiveOpResult.Cancelled
                    }
                    if (entry.isDir) {
                        zos.putNextEntry(ZipEntry("${entry.relPath}/"))
                        zos.closeEntry()
                    } else {
                        val ze = ZipEntry(entry.relPath).apply { time = entry.file.lastModified() }
                        zos.putNextEntry(ze)
                        BufferedInputStream(FileInputStream(entry.file), 32768).use { bis ->
                            var len: Int
                            while (bis.read(buf).also { len = it } > 0) {
                                if (isCancelled()) {
                                    try { outFile.delete() } catch (_: Exception) {}
                                    return ArchiveOpResult.Cancelled
                                }
                                zos.write(buf, 0, len)
                                done += len
                                onProgress(entry.file.name, done, total)
                            }
                        }
                        zos.closeEntry()
                    }
                }
            }
            ArchiveOpResult.Success(outFile.name)
        } catch (_: Throwable) {
            try { outFile.delete() } catch (_: Exception) {}
            ArchiveOpResult.Error(primaryErr.message ?: "Compression failed")
        }
    }
}

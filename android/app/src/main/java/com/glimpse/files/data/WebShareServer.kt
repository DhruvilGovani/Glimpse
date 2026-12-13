package com.glimpse.files.data

import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket

data class WebShareConfig(
    val shareRoot: File,
    val storageRoot: File,
    val port: Int,
    val useHttps: Boolean,
    val requirePin: Boolean,
    val pin: String,
    val allowUpload: Boolean,
    val allowDelete: Boolean,
    val localIp: String,
    val onMediaChanged: (File) -> Unit,
    val onStatsChanged: (WebShareStats) -> Unit
)

class WebShareServer {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private val sessions = ConcurrentHashMap<String, Long>()
    private val secureRandom = SecureRandom()

    private val reqCount = AtomicInteger(0)
    private val dlCount = AtomicInteger(0)
    private val upCount = AtomicInteger(0)
    private val logsLock = Any()
    private val logBuffer = ArrayList<WebShareLogEntry>(16)

    @Volatile
    private var activeConfig: WebShareConfig? = null

    @Volatile
    private var cachedTlsIp: String? = null

    @Volatile
    private var cachedSslContext: SSLContext? = null

    @Volatile
    private var cachedFingerprint: String = ""

    fun start(config: WebShareConfig) {
        stop()
        activeConfig = config
        sessions.clear()
        reqCount.set(0)
        dlCount.set(0)
        upCount.set(0)
        synchronized(logsLock) { logBuffer.clear() }

        val safePort = config.port.coerceIn(1024, 65535)
        val socket: ServerSocket = if (config.useHttps) {
            val (ctx, fp) = getOrCreateTlsContext(config.localIp)
            cachedFingerprint = fp
            (ctx.serverSocketFactory.createServerSocket(safePort) as SSLServerSocket).apply {
                reuseAddress = true
                needClientAuth = false
            }
        } else {
            cachedFingerprint = ""
            ServerSocket(safePort).apply {
                reuseAddress = true
            }
        }

        serverSocket = socket
        running.set(true)
        emitStats(config)

        val pool = Executors.newFixedThreadPool(8) { r ->
            Thread(r, "GlimpseWebShare").apply { isDaemon = true }
        }
        executor = pool

        Thread({
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    client.soTimeout = 30_000
                    pool.execute { handleClient(client, config) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }, "GlimpseWebShareAccept").apply { isDaemon = true }.start()
    }

    fun stop() {
        running.set(false)
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        try { executor?.shutdownNow() } catch (_: Exception) {}
        executor = null
        sessions.clear()
    }

    private fun getOrCreateTlsContext(localIp: String): Pair<SSLContext, String> {
        val prev = cachedSslContext
        if (prev != null && cachedTlsIp == localIp && cachedFingerprint.isNotEmpty()) {
            return prev to cachedFingerprint
        }
        val (ctx, fp) = SelfSignedCertHelper.createSslContext(localIp)
        cachedTlsIp = localIp
        cachedSslContext = ctx
        cachedFingerprint = fp
        return ctx to fp
    }

    private fun recordEvent(config: WebShareConfig, method: String, detail: String, clientIp: String, isDl: Boolean = false, isUp: Boolean = false) {
        reqCount.incrementAndGet()
        if (isDl) dlCount.incrementAndGet()
        if (isUp) upCount.incrementAndGet()
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(logsLock) {
            logBuffer.add(0, WebShareLogEntry(timeStr, method, detail, clientIp))
            if (logBuffer.size > 14) {
                logBuffer.subList(14, logBuffer.size).clear()
            }
        }
        emitStats(config)
    }

    private fun emitStats(config: WebShareConfig) {
        val snapLogs = synchronized(logsLock) { logBuffer.toList() }
        config.onStatsChanged(
            WebShareStats(
                requests = reqCount.get(),
                downloads = dlCount.get(),
                uploads = upCount.get(),
                certFingerprint = cachedFingerprint,
                logs = snapLogs
            )
        )
    }

    private fun handleClient(socket: Socket, config: WebShareConfig) {
        val clientIp = socket.inetAddress?.hostAddress ?: "unknown"
        try {
            val bis = BufferedInputStream(socket.getInputStream(), 64 * 1024)
            val out = socket.getOutputStream()

            val headerBytes = readHeaderBlock(bis) ?: return
            val headerText = String(headerBytes, StandardCharsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            if (lines.isEmpty()) return

            val reqParts = lines[0].split(' ', limit = 3)
            if (reqParts.size < 2) return
            val method = reqParts[0].uppercase(Locale.US)
            val rawTarget = reqParts[1]
            val qIdx = rawTarget.indexOf('?')
            val pathOnly = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val queryParams = parseQueryParams(if (qIdx >= 0) rawTarget.substring(qIdx + 1) else "")

            val headers = HashMap<String, String>()
            for (i in 1 until lines.size) {
                val colon = lines[i].indexOf(':')
                if (colon > 0) {
                    val k = lines[i].substring(0, colon).trim().lowercase(Locale.US)
                    val v = lines[i].substring(colon + 1).trim()
                    headers[k] = v
                }
            }

            val contentLength = headers["content-length"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val isAuthed = !config.requirePin || isSessionValid(headers["cookie"])

            if (pathOnly == "/api/login" && method == "POST") {
                val body = readExactBytes(bis, minOf(contentLength, 4096L).toInt())
                val suppliedPin = try {
                    JSONObject(String(body, StandardCharsets.UTF_8)).optString("pin", "")
                } catch (_: Exception) {
                    ""
                }
                if (MessageDigest.isEqual(
                        suppliedPin.toByteArray(StandardCharsets.UTF_8),
                        config.pin.toByteArray(StandardCharsets.UTF_8)
                    )
                ) {
                    val token = generateSessionToken()
                    sessions[token] = System.currentTimeMillis() + 12L * 3600_000L
                    val secFlag = if (config.useHttps) "; Secure" else ""
                    val cookieVal = "glimpse_sid=$token; Path=/; HttpOnly; SameSite=Lax$secFlag"
                    recordEvent(config, "AUTH", "Unlocked session", clientIp)
                    sendJson(out, 200, JSONObject().put("ok", true), extraHeaders = mapOf("Set-Cookie" to cookieVal))
                } else {
                    recordEvent(config, "AUTH", "Invalid PIN attempt", clientIp)
                    sendJson(out, 401, JSONObject().put("ok", false).put("error", "Invalid PIN"))
                }
                return
            }

            if (pathOnly == "/api/logout" && method == "POST") {
                extractSidCookie(headers["cookie"])?.let { sessions.remove(it) }
                sendJson(
                    out,
                    200,
                    JSONObject().put("ok", true),
                    extraHeaders = mapOf("Set-Cookie" to "glimpse_sid=; Path=/; Max-Age=0")
                )
                return
            }

            if (!isAuthed) {
                if (pathOnly == "/" || pathOnly == "/login") {
                    sendHtml(out, buildPortalHtml(config, requiresAuth = true))
                } else {
                    sendJson(out, 401, JSONObject().put("error", "Unauthorized"))
                }
                return
            }

            when {
                pathOnly == "/" && method == "GET" -> {
                    recordEvent(config, "VIEW", "Opened portal", clientIp)
                    sendHtml(out, buildPortalHtml(config, requiresAuth = false))
                }

                pathOnly == "/api/info" && method == "GET" -> {
                    val rootName = if (config.shareRoot.canonicalPath == config.storageRoot.canonicalPath) {
                        "Internal Storage"
                    } else {
                        config.shareRoot.name
                    }
                    sendJson(
                        out,
                        200,
                        JSONObject()
                            .put("rootName", rootName)
                            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                            .put("https", config.useHttps)
                            .put("canUpload", config.allowUpload)
                            .put("canDelete", config.allowDelete)
                            .put("requirePin", config.requirePin)
                    )
                }

                pathOnly == "/api/list" && method == "GET" -> {
                    val rel = queryParams["path"].orEmpty()
                    val dir = safeResolve(config, rel)
                    if (dir == null || !dir.isDirectory) {
                        sendJson(out, 404, JSONObject().put("error", "Folder not found"))
                        return
                    }
                    val entriesArr = JSONArray()
                    val children = dir.listFiles()
                        ?.filter { f ->
                            val n = f.name
                            n != ".glimpse_trash" && n != ".glimpse_wallet" && !n.startsWith(".")
                        }
                        ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
                        ?: emptyList()
                    for (child in children) {
                        entriesArr.put(
                            JSONObject()
                                .put("name", child.name)
                                .put("isDir", child.isDirectory)
                                .put("size", if (child.isDirectory) 0L else child.length())
                                .put("modifiedMs", child.lastModified())
                                .put("ext", if (child.isDirectory) "" else child.extension.lowercase(Locale.ROOT))
                        )
                    }
                    sendJson(out, 200, JSONObject().put("path", normalizeRel(rel)).put("items", entriesArr))
                }

                (pathOnly == "/api/download" || pathOnly == "/api/raw") && (method == "GET" || method == "HEAD") -> {
                    val rel = queryParams["path"].orEmpty()
                    val target = safeResolve(config, rel)
                    if (target == null || !target.isFile) {
                        sendText(out, 404, "File not found")
                        return
                    }
                    val inline = pathOnly == "/api/raw"
                    if (method == "GET" && headers["range"] == null) {
                        recordEvent(config, if (inline) "RAW" else "DL", target.name, clientIp, isDl = !inline)
                    }
                    serveFile(
                        out = out,
                        file = target,
                        inline = inline,
                        rangeHeader = headers["range"],
                        headOnly = method == "HEAD"
                    )
                }

                pathOnly == "/api/zip" && method == "GET" -> {
                    val rel = queryParams["path"].orEmpty()
                    val dir = safeResolve(config, rel)
                    if (dir == null || !dir.isDirectory) {
                        sendText(out, 404, "Folder not found")
                        return
                    }
                    val zipName = (dir.name.ifBlank { "Glimpse_Share" }).replace("\"", "_") + ".zip"
                    recordEvent(config, "ZIP", zipName, clientIp, isDl = true)
                    serveFolderAsZip(out, dir, zipName)
                }

                pathOnly == "/api/upload" && method == "POST" -> {
                    if (!config.allowUpload) {
                        sendJson(out, 403, JSONObject().put("error", "Uploads are disabled"))
                        return
                    }
                    val dirRel = queryParams["path"].orEmpty()
                    val targetDir = safeResolve(config, dirRel)
                    if (targetDir == null || !targetDir.isDirectory) {
                        sendJson(out, 404, JSONObject().put("error", "Target folder not found"))
                        return
                    }
                    val cType = headers["content-type"].orEmpty()
                    if (cType.lowercase(Locale.US).startsWith("multipart/form-data")) {
                        val boundary = extractMultipartBoundary(cType)
                        if (boundary.isNullOrEmpty()) {
                            sendJson(out, 400, JSONObject().put("error", "Missing multipart boundary"))
                            return
                        }
                        val saved = saveMultipartUpload(bis, contentLength, boundary, targetDir, config)
                        recordEvent(config, "UP", "${saved.size} file(s)", clientIp, isUp = saved.isNotEmpty())
                        sendJson(out, 200, JSONObject().put("ok", true).put("count", saved.size))
                    } else {
                        val rawName = queryParams["name"].orEmpty()
                        val safeName = sanitizeUploadFileName(rawName)
                        if (safeName == null) {
                            sendJson(out, 400, JSONObject().put("error", "Invalid file name"))
                            return
                        }
                        val destFile = uniqueTargetFile(targetDir, safeName)
                        if (!isInsideRoot(config, destFile)) {
                            sendJson(out, 403, JSONObject().put("error", "Access denied"))
                            return
                        }
                        FileOutputStream(destFile).use { fos ->
                            copyLimited(bis, fos, contentLength)
                            fos.flush()
                        }
                        config.onMediaChanged(destFile)
                        recordEvent(config, "UP", destFile.name, clientIp, isUp = true)
                        sendJson(out, 200, JSONObject().put("ok", true).put("name", destFile.name))
                    }
                }

                pathOnly == "/api/mkdir" && method == "POST" -> {
                    if (!config.allowUpload) {
                        sendJson(out, 403, JSONObject().put("error", "Folder creation disabled"))
                        return
                    }
                    val dirRel = queryParams["path"].orEmpty()
                    val parentDir = safeResolve(config, dirRel)
                    val body = readExactBytes(bis, minOf(contentLength, 4096L).toInt())
                    val rawName = try {
                        JSONObject(String(body, StandardCharsets.UTF_8)).optString("name", "")
                    } catch (_: Exception) {
                        queryParams["name"].orEmpty()
                    }
                    val safeName = sanitizeUploadFileName(rawName)
                    if (parentDir == null || !parentDir.isDirectory || safeName == null) {
                        sendJson(out, 400, JSONObject().put("error", "Invalid folder path"))
                        return
                    }
                    val createdDir = File(parentDir, safeName)
                    if (!isInsideRoot(config, createdDir)) {
                        sendJson(out, 403, JSONObject().put("error", "Access denied"))
                        return
                    }
                    val ok = createdDir.mkdirs() || createdDir.isDirectory
                    if (ok) {
                        recordEvent(config, "DIR", createdDir.name, clientIp)
                    }
                    sendJson(out, if (ok) 200 else 500, JSONObject().put("ok", ok))
                }

                pathOnly == "/api/delete" && method == "POST" -> {
                    if (!config.allowDelete) {
                        sendJson(out, 403, JSONObject().put("error", "Remote delete disabled"))
                        return
                    }
                    val body = readExactBytes(bis, minOf(contentLength, 4096L).toInt())
                    val rel = try {
                        JSONObject(String(body, StandardCharsets.UTF_8)).optString("path", "")
                    } catch (_: Exception) {
                        queryParams["path"].orEmpty()
                    }
                    val target = safeResolve(config, rel)
                    if (target == null || target.canonicalPath == config.shareRoot.canonicalPath) {
                        sendJson(out, 403, JSONObject().put("error", "Cannot delete share root"))
                        return
                    }
                    val name = target.name
                    val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
                    if (ok) {
                        config.onMediaChanged(target)
                        recordEvent(config, "DEL", name, clientIp)
                    }
                    sendJson(out, if (ok) 200 else 500, JSONObject().put("ok", ok))
                }

                else -> {
                    sendJson(out, 404, JSONObject().put("error", "Not found"))
                }
            }
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun readHeaderBlock(input: InputStream): ByteArray? {
        val baos = ByteArrayOutputStream(1024)
        var state = 0
        while (baos.size() < 65536) {
            val b = input.read()
            if (b < 0) return if (baos.size() > 0) baos.toByteArray() else null
            baos.write(b)
            state = when (state) {
                0 -> if (b == 13) 1 else 0
                1 -> if (b == 10) 2 else if (b == 13) 1 else 0
                2 -> if (b == 13) 3 else 0
                3 -> if (b == 10) return baos.toByteArray() else if (b == 13) 1 else 0
                else -> 0
            }
        }
        return baos.toByteArray()
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        if (count <= 0) return ByteArray(0)
        val buf = ByteArray(count)
        var off = 0
        while (off < count) {
            val r = input.read(buf, off, count - off)
            if (r <= 0) break
            off += r
        }
        return if (off == count) buf else buf.copyOf(off)
    }

    private fun copyLimited(input: InputStream, out: OutputStream, limit: Long) {
        if (limit <= 0L) return
        val buf = ByteArray(64 * 1024)
        var rem = limit
        while (rem > 0L) {
            val toRead = minOf(rem, buf.size.toLong()).toInt()
            val r = input.read(buf, 0, toRead)
            if (r <= 0) break
            out.write(buf, 0, r)
            rem -= r
        }
    }

    private fun saveMultipartUpload(
        bis: BufferedInputStream,
        contentLength: Long,
        boundary: String,
        targetDir: File,
        config: WebShareConfig
    ): List<String> {
        val limited = BoundedInputStream(bis, contentLength)
        val firstBoundary = "--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        val nextBoundary = "\r\n--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        val saved = ArrayList<String>()

        if (!skipToMarker(limited, firstBoundary)) return saved
        val crlf = readExactBytes(limited, 2)
        if (crlf.size < 2 || (crlf[0] == '-'.code.toByte() && crlf[1] == '-'.code.toByte())) return saved

        while (true) {
            val partHdrBytes = readHeaderBlock(limited) ?: break
            val partHdr = String(partHdrBytes, StandardCharsets.UTF_8)
            val fileNameMatch = Regex("filename=\"([^\"]*)\"").find(partHdr)
            val rawName = fileNameMatch?.groupValues?.getOrNull(1).orEmpty()
            val safeName = sanitizeUploadFileName(rawName)

            val destFile = if (safeName != null) uniqueTargetFile(targetDir, safeName) else null
            val validDest = destFile != null && isInsideRoot(config, destFile)

            val partOut: OutputStream = if (validDest) FileOutputStream(destFile) else NullOutputStream
            val hitEnd = partOut.use { sink ->
                copyUntilBoundary(limited, sink, nextBoundary)
            }
            if (validDest && destFile != null) {
                config.onMediaChanged(destFile)
                saved.add(destFile.name)
            }
            val trailer = readExactBytes(limited, 2)
            if (!hitEnd || trailer.size < 2 || (trailer[0] == '-'.code.toByte() && trailer[1] == '-'.code.toByte())) {
                break
            }
        }
        return saved
    }

    private fun skipToMarker(input: InputStream, marker: ByteArray): Boolean {
        var matched = 0
        while (true) {
            val b = input.read()
            if (b < 0) return false
            if (b.toByte() == marker[matched]) {
                matched++
                if (matched == marker.size) return true
            } else {
                matched = if (b.toByte() == marker[0]) 1 else 0
            }
        }
    }

    private fun copyUntilBoundary(input: InputStream, out: OutputStream, boundary: ByteArray): Boolean {
        val mLen = boundary.size
        val window = ByteArray(64 * 1024 + mLen)
        var filled = 0
        while (true) {
            val r = input.read(window, filled, window.size - filled)
            val total = if (r > 0) filled + r else filled
            if (total == 0) return false

            val idx = indexOfBytes(window, total, boundary)
            if (idx >= 0) {
                if (idx > 0) out.write(window, 0, idx)
                val afterMarkerStart = idx + mLen
                val leftover = total - afterMarkerStart
                if (leftover > 0 && input is BoundedInputStream) {
                    input.pushBack(window, afterMarkerStart, leftover)
                }
                return true
            }

            if (r <= 0) {
                out.write(window, 0, total)
                return false
            }

            val keepTail = minOf(total, mLen - 1)
            val flushCount = total - keepTail
            if (flushCount > 0) {
                out.write(window, 0, flushCount)
                System.arraycopy(window, flushCount, window, 0, keepTail)
            }
            filled = keepTail
        }
    }

    private fun indexOfBytes(haystack: ByteArray, hayLen: Int, needle: ByteArray): Int {
        if (needle.isEmpty() || hayLen < needle.size) return -1
        val limit = hayLen - needle.size
        outer@ for (i in 0..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun serveFile(
        out: OutputStream,
        file: File,
        inline: Boolean,
        rangeHeader: String?,
        headOnly: Boolean
    ) {
        val totalLen = file.length()
        val mime = guessMimeType(file)
        val dispType = if (inline) "inline" else "attachment"
        val cleanName = file.name.replace("\"", "_")

        var start = 0L
        var end = (totalLen - 1L).coerceAtLeast(0L)
        var partial = false

        if (!rangeHeader.isNullOrBlank() && totalLen > 0L) {
            val cleaned = rangeHeader.trim().removePrefix("bytes=")
            val dash = cleaned.indexOf('-')
            if (dash >= 0) {
                val sPart = cleaned.substring(0, dash).trim()
                val ePart = cleaned.substring(dash + 1).trim()
                if (sPart.isEmpty() && ePart.isNotEmpty()) {
                    val suffix = ePart.toLongOrNull() ?: 0L
                    start = (totalLen - suffix).coerceAtLeast(0L)
                    end = totalLen - 1L
                    partial = true
                } else if (sPart.isNotEmpty()) {
                    start = (sPart.toLongOrNull() ?: 0L).coerceIn(0L, totalLen - 1L)
                    end = (ePart.toLongOrNull() ?: (totalLen - 1L)).coerceIn(start, totalLen - 1L)
                    partial = true
                }
            }
        }

        val contentLen = if (totalLen == 0L) 0L else (end - start + 1L)
        val sb = StringBuilder()
        sb.append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: $mime\r\n")
        sb.append("Content-Length: $contentLen\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        sb.append("Content-Disposition: $dispType; filename=\"$cleanName\"\r\n")
        sb.append("Cache-Control: no-store\r\n")
        if (partial) {
            sb.append("Content-Range: bytes $start-$end/$totalLen\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(StandardCharsets.ISO_8859_1))

        if (!headOnly && contentLen > 0L) {
            FileInputStream(file).use { fis ->
                var toSkip = start
                while (toSkip > 0L) {
                    val skipped = fis.skip(toSkip)
                    if (skipped <= 0L) {
                        if (fis.read() < 0) break
                        toSkip--
                    } else {
                        toSkip -= skipped
                    }
                }
                copyLimited(fis, out, contentLen)
            }
        }
        out.flush()
    }

    private fun serveFolderAsZip(out: OutputStream, dir: File, zipName: String) {
        val hdr = StringBuilder()
            .append("HTTP/1.1 200 OK\r\n")
            .append("Content-Type: application/zip\r\n")
            .append("Content-Disposition: attachment; filename=\"$zipName\"\r\n")
            .append("Cache-Control: no-store\r\n")
            .append("Connection: close\r\n\r\n")
            .toString()
        out.write(hdr.toByteArray(StandardCharsets.ISO_8859_1))

        val zos = ZipOutputStream(out)
        fun walk(cur: File, prefix: String) {
            val kids = cur.listFiles() ?: return
            for (k in kids) {
                if (k.name == ".glimpse_trash" || k.name == ".glimpse_wallet" || k.name.startsWith(".")) continue
                val rel = if (prefix.isEmpty()) k.name else "$prefix/${k.name}"
                if (k.isDirectory) {
                    zos.putNextEntry(ZipEntry("$rel/"))
                    zos.closeEntry()
                    walk(k, rel)
                } else if (k.isFile) {
                    zos.putNextEntry(ZipEntry(rel))
                    FileInputStream(k).use { it.copyTo(zos, 32 * 1024) }
                    zos.closeEntry()
                }
            }
        }
        walk(dir, "")
        zos.finish()
        zos.flush()
    }

    private fun sendHtml(out: OutputStream, html: String) {
        val bytes = html.toByteArray(StandardCharsets.UTF_8)
        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(hdr.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun sendText(out: OutputStream, status: Int, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val msg = statusReason(status)
        val hdr = "HTTP/1.1 $status $msg\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(hdr.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun sendJson(
        out: OutputStream,
        status: Int,
        json: JSONObject,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val bytes = json.toString().toByteArray(StandardCharsets.UTF_8)
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $status ${statusReason(status)}\r\n")
        sb.append("Content-Type: application/json; charset=utf-8\r\n")
        sb.append("Content-Length: ${bytes.size}\r\n")
        sb.append("Cache-Control: no-store\r\n")
        extraHeaders.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(StandardCharsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun statusReason(code: Int): String = when (code) {
        200 -> "OK"
        206 -> "Partial Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        else -> "Internal Server Error"
    }

    private fun isSessionValid(cookieHeader: String?): Boolean {
        val sid = extractSidCookie(cookieHeader) ?: return false
        val exp = sessions[sid] ?: return false
        if (System.currentTimeMillis() > exp) {
            sessions.remove(sid)
            return false
        }
        return true
    }

    private fun extractSidCookie(cookieHeader: String?): String? {
        if (cookieHeader.isNullOrBlank()) return null
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("glimpse_sid=") }
            ?.removePrefix("glimpse_sid=")
            ?.trim()
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun normalizeRel(raw: String): String {
        val segs = raw.replace('\\', '/')
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
        return segs.joinToString("/")
    }

    private fun safeResolve(config: WebShareConfig, rel: String): File? {
        val cleanRel = normalizeRel(rel)
        if (cleanRel.split('/').any { it == ".glimpse_trash" || it == ".glimpse_wallet" }) return null
        val target = if (cleanRel.isEmpty()) config.shareRoot else File(config.shareRoot, cleanRel)
        return if (isInsideRoot(config, target)) target else null
    }

    private fun isInsideRoot(config: WebShareConfig, file: File): Boolean = try {
        val rootPath = config.shareRoot.canonicalPath
        val targetPath = file.canonicalPath
        (targetPath == rootPath || targetPath.startsWith(rootPath + File.separator)) &&
            !targetPath.contains("${File.separator}.glimpse_trash") &&
            !targetPath.contains("${File.separator}.glimpse_wallet")
    } catch (_: Exception) {
        false
    }

    private fun sanitizeUploadFileName(raw: String): String? {
        val clean = raw.replace('\\', '/').substringAfterLast('/').trim()
        if (clean.isEmpty() || clean == "." || clean == ".." || clean.startsWith(".glimpse_")) return null
        return clean.replace(Regex("[\\r\\n\\u0000]"), "_")
    }

    private fun uniqueTargetFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 1
        while (candidate.exists() && n < 500) {
            candidate = File(dir, "$stem ($n)$ext")
            n++
        }
        return candidate
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = HashMap<String, String>()
        query.split('&').forEach { pair ->
            if (pair.isEmpty()) return@forEach
            val eq = pair.indexOf('=')
            val k = if (eq >= 0) decodeUrl(pair.substring(0, eq)) else decodeUrl(pair)
            val v = if (eq >= 0) decodeUrl(pair.substring(eq + 1)) else ""
            if (k.isNotEmpty()) map[k] = v
        }
        return map
    }

    private fun decodeUrl(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%20"), StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        s
    }

    private fun extractMultipartBoundary(contentType: String): String? {
        val parts = contentType.split(';')
        for (p in parts) {
            val trimmed = p.trim()
            if (trimmed.startsWith("boundary=", ignoreCase = true)) {
                return trimmed.substringAfter('=').trim().removeSurrounding("\"")
            }
        }
        return null
    }

    private fun guessMimeType(file: File): String = when (file.extension.lowercase(Locale.ROOT)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/aac"
        "wav" -> "audio/wav"
        "ogg", "opus" -> "audio/ogg"
        "pdf" -> "application/pdf"
        "txt", "md", "log", "csv", "lrc" -> "text/plain; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "xml" -> "application/xml; charset=utf-8"
        "html", "htm" -> "text/html; charset=utf-8"
        "zip" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        else -> "application/octet-stream"
    }

    private fun buildPortalHtml(config: WebShareConfig, requiresAuth: Boolean): String {
        val protoBadge = if (config.useHttps) "HTTPS · TLS" else "HTTP · LAN"
        val bodyHtml = if (requiresAuth) buildLoginBody(protoBadge) else buildBrowserBody(protoBadge)
        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Glimpse Web Share</title>
<style>
:root{--bg1:#0b1120;--bg2:#131c31;--glass:rgba(255,255,255,.07);--glass2:rgba(255,255,255,.12);--bdr:rgba(255,255,255,.15);--ink:#f1f5f9;--muted:#94a3b8;--accent:#38bdf8;--good:#17b88a;--danger:#f43f5e}
*{box-sizing:border-box}body{margin:0;min-height:100vh;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;color:var(--ink);background:radial-gradient(circle at 15% 10%,rgba(56,189,248,.18),transparent 42%),radial-gradient(circle at 85% 90%,rgba(123,97,255,.16),transparent 42%),linear-gradient(160deg,var(--bg1),var(--bg2))}
.wrap{max-width:980px;margin:0 auto;padding:20px 16px 48px}
.card{background:var(--glass);backdrop-filter:blur(20px);-webkit-backdrop-filter:blur(20px);border:1px solid var(--bdr);border-radius:22px;box-shadow:0 18px 50px rgba(0,0,0,.35)}
.top{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:12px;padding:16px 20px;margin-bottom:14px}
.brand{display:flex;align-items:center;gap:10px}.logo{width:38px;height:38px;border-radius:12px;background:rgba(56,189,248,.18);border:1px solid rgba(56,189,248,.4);display:grid;place-items:center;font-weight:800;color:var(--accent)}
.badge{font-size:11px;font-weight:700;padding:4px 10px;border-radius:999px;background:rgba(23,184,138,.18);border:1px solid rgba(23,184,138,.45);color:var(--good)}
.toolbar{display:flex;flex-wrap:wrap;gap:8px;align-items:center;padding:12px 16px;margin-bottom:14px}
input[type=text],input[type=password]{background:rgba(255,255,255,.06);border:1px solid var(--bdr);color:var(--ink);border-radius:12px;padding:9px 12px;font-size:14px;outline:none}
input:focus{border-color:var(--accent)}
.btn{cursor:pointer;border:1px solid var(--bdr);background:var(--glass2);color:var(--ink);border-radius:12px;padding:9px 14px;font-size:13px;font-weight:600;transition:transform .12s,background .15s}
.btn:hover{background:rgba(255,255,255,.18)}.btn:active{transform:scale(.96)}
.btn-accent{background:rgba(56,189,248,.22);border-color:rgba(56,189,248,.5);color:var(--accent)}
.btn-danger{background:rgba(244,63,94,.16);border-color:rgba(244,63,94,.4);color:#fda4af}
.crumbs{display:flex;flex-wrap:wrap;gap:6px;align-items:center;padding:10px 16px;margin-bottom:12px;font-size:13px}
.crumb{cursor:pointer;color:var(--accent);font-weight:600;padding:3px 8px;border-radius:8px;background:rgba(56,189,248,.12)}
.list{overflow:hidden}.row{display:flex;align-items:center;gap:12px;padding:12px 16px;border-bottom:1px solid rgba(255,255,255,.07);transition:background .12s}.row:last-child{border-bottom:0}.row:hover{background:rgba(255,255,255,.05)}
.ico{width:38px;height:38px;border-radius:11px;display:grid;place-items:center;background:rgba(255,255,255,.08);font-size:18px;flex-shrink:0}
.meta{flex:1;min-width:0;cursor:pointer}.name{font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.sub{font-size:12px;color:var(--muted);margin-top:2px}
.acts{display:flex;gap:6px;flex-shrink:0}
.drop{border:1.5px dashed rgba(56,189,248,.45);border-radius:16px;padding:14px;text-align:center;color:var(--muted);margin-bottom:14px;font-size:13px;transition:background .15s}
.drop.over{background:rgba(56,189,248,.14);color:var(--ink)}
.prog{height:6px;background:rgba(255,255,255,.1);border-radius:99px;overflow:hidden;margin-top:8px;display:none}.prog>div{height:100%;width:0;background:var(--accent)}
.gate{max-width:380px;margin:12vh auto;padding:28px 24px;text-align:center}
.modal{position:fixed;inset:0;background:rgba(5,9,18,.82);backdrop-filter:blur(10px);display:none;align-items:center;justify-content:center;padding:18px;z-index:50}
.modal-box{max-width:860px;width:100%;max-height:88vh;display:flex;flex-direction:column;overflow:hidden}
.modal-body{padding:14px;overflow:auto;display:grid;place-items:center}
.modal-body img,.modal-body video{max-width:100%;max-height:70vh;border-radius:12px}
.modal-body pre{width:100%;white-space:pre-wrap;word-break:break-word;font-size:13px;color:var(--ink);margin:0}
</style>
</head>
<body>
<div class="wrap" id="app">
$bodyHtml
</div>
</body>
</html>"""
    }

    private fun buildLoginBody(protoBadge: String): String = """
<div class="card gate">
  <div class="logo" style="margin:0 auto 14px;width:54px;height:54px;font-size:22px;border-radius:16px">🔒</div>
  <h2 style="margin:0 0 6px">Glimpse Web Share</h2>
  <p style="margin:0 0 18px;font-size:13px;color:var(--muted)">$protoBadge · Enter access PIN to continue</p>
  <input id="pinInput" type="password" placeholder="Access PIN" style="width:100%;text-align:center;font-size:18px;letter-spacing:4px;margin-bottom:12px" autofocus>
  <button class="btn btn-accent" style="width:100%;padding:11px" onclick="doLogin()">Unlock</button>
  <div id="loginErr" style="margin-top:10px;font-size:12px;color:#fda4af"></div>
</div>
<script>
document.getElementById('pinInput').addEventListener('keydown',e=>{if(e.key==='Enter')doLogin();});
async function doLogin(){
  const pin=document.getElementById('pinInput').value;
  const r=await fetch('/api/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({pin})});
  if(r.ok)location.reload();else document.getElementById('loginErr').textContent='Incorrect PIN';
}
</script>"""

    private fun buildBrowserBody(protoBadge: String): String = """
<div class="card top">
  <div class="brand">
    <div class="logo">G</div>
    <div>
      <div style="font-weight:800;font-size:17px" id="rootTitle">Glimpse Share</div>
      <div style="font-size:12px;color:var(--muted)" id="devSub">Connected via LAN</div>
    </div>
  </div>
  <div style="display:flex;align-items:center;gap:8px">
    <span class="badge">$protoBadge</span>
    <button class="btn" id="logoutBtn" style="display:none" onclick="doLogout()">Lock</button>
  </div>
</div>

<div class="card toolbar">
  <input id="q" type="text" placeholder="Filter current folder..." style="flex:1;min-width:160px" oninput="render()">
  <button class="btn" onclick="loadDir(curPath)">Refresh</button>
  <button class="btn" id="zipFolderBtn" onclick="dlZip(curPath)">Download ZIP</button>
  <button class="btn" id="mkdirBtn" style="display:none" onclick="mkDir()">+ Folder</button>
  <button class="btn btn-accent" id="upBtn" style="display:none" onclick="document.getElementById('filePick').click()">Upload</button>
  <input id="filePick" type="file" multiple style="display:none" onchange="uploadFiles(this.files)">
</div>

<div class="card drop" id="dropZone" style="display:none">
  Drop files here to upload directly into <strong id="dropLabel">/</strong>
  <div class="prog" id="upProg"><div id="upBar"></div></div>
  <div id="upStat" style="margin-top:6px;font-size:12px;color:var(--accent)"></div>
</div>

<div class="card crumbs" id="crumbs"></div>
<div class="card list" id="fileList"></div>

<div class="modal" id="previewModal" onclick="if(event.target===this)closePreview()">
  <div class="card modal-box">
    <div style="display:flex;justify-content:space-between;align-items:center;padding:12px 16px;border-bottom:1px solid var(--bdr)">
      <strong id="pTitle" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap">Preview</strong>
      <div style="display:flex;gap:8px">
        <a id="pDl" class="btn btn-accent" style="text-decoration:none">Download</a>
        <button class="btn" onclick="closePreview()">Close</button>
      </div>
    </div>
    <div class="modal-body" id="pBody"></div>
  </div>
</div>

<script>
let curPath='',info={},items=[],visibleItems=[];
function fmtBytes(b){if(!b)return '0 B';const u=['B','KB','MB','GB','TB'];let i=0,v=b;while(v>=1024&&i<u.length-1){v/=1024;i++;}return (i===0?v:v.toFixed(1))+' '+u[i];}
function joinP(p,n){return p?(p+'/'+n):n;}
function esc(s){return String(s).replace(/[&<>"']/g,m=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[m]));}
function iconFor(it){if(it.isDir)return '📁';const e=it.ext;if(['jpg','jpeg','png','webp','gif'].includes(e))return '🖼️';if(['mp4','mkv','webm','mov'].includes(e))return '🎬';if(['mp3','flac','m4a','wav','ogg','opus'].includes(e))return '🎵';if(['zip','rar','7z','tar','gz'].includes(e))return '🗜️';if(e==='pdf')return '📕';if(e==='apk')return '🤖';return '📄';}

async function init(){
  const r=await fetch('/api/info');if(r.status===401){location.reload();return;}
  info=await r.json();
  document.getElementById('rootTitle').textContent=info.rootName||'Glimpse Share';
  document.getElementById('devSub').textContent=info.device||'Android Device';
  if(info.requirePin)document.getElementById('logoutBtn').style.display='inline-block';
  if(info.canUpload){
    document.getElementById('upBtn').style.display='inline-block';
    document.getElementById('mkdirBtn').style.display='inline-block';
    const dz=document.getElementById('dropZone');dz.style.display='block';
    dz.ondragover=e=>{e.preventDefault();dz.classList.add('over');};
    dz.ondragleave=()=>dz.classList.remove('over');
    dz.ondrop=e=>{e.preventDefault();dz.classList.remove('over');uploadFiles(e.dataTransfer.files);};
  }
  loadDir('');
}

async function loadDir(p){
  curPath=p;
  const r=await fetch('/api/list?path='+encodeURIComponent(p));
  if(r.status===401){location.reload();return;}
  const d=await r.json();
  items=d.items||[];
  document.getElementById('dropLabel').textContent='/'+(curPath||'');
  renderCrumbs();render();
}

function renderCrumbs(){
  const parts=curPath?curPath.split('/'):[];
  const el=document.getElementById('crumbs');
  el.innerHTML='';
  const addC=(label,target)=>{const sp=document.createElement('span');sp.className='crumb';sp.textContent=label;sp.onclick=()=>loadDir(target);el.appendChild(sp);};
  addC('Root','');
  let acc='';
  parts.forEach(pt=>{
    acc=joinP(acc,pt);
    const snap=acc;
    const sep=document.createElement('span');sep.style.color='var(--muted)';sep.textContent='/';el.appendChild(sep);
    addC(pt,snap);
  });
}

function render(){
  const q=document.getElementById('q').value.trim().toLowerCase();
  visibleItems=q?items.filter(x=>x.name.toLowerCase().includes(q)):items;
  const host=document.getElementById('fileList');
  if(!visibleItems.length){host.innerHTML='<div style="padding:28px;text-align:center;color:var(--muted)">Folder is empty</div>';return;}
  host.innerHTML=visibleItems.map((it,idx)=>{
    const full=joinP(curPath,it.name);
    const meta=it.isDir?'Folder':fmtBytes(it.size);
    const dlBtn=it.isDir?('<button class="btn" onclick="dlZipIdx('+idx+')">ZIP</button>'):('<a class="btn btn-accent" style="text-decoration:none" href="/api/download?path='+encodeURIComponent(full)+'">Save</a>');
    const delBtn=info.canDelete?('<button class="btn btn-danger" onclick="delItemIdx('+idx+')">Del</button>'):'';
    return '<div class="row"><div class="ico">'+iconFor(it)+'</div><div class="meta" onclick="openIdx('+idx+')"><div class="name">'+esc(it.name)+'</div><div class="sub">'+meta+'</div></div><div class="acts">'+dlBtn+delBtn+'</div></div>';
  }).join('');
}

function openIdx(idx){
  const it=visibleItems[idx];if(!it)return;
  const full=joinP(curPath,it.name);
  if(it.isDir)loadDir(full);else openPreview(full,it.name,it.ext);
}
function dlZipIdx(idx){const it=visibleItems[idx];if(it)dlZip(joinP(curPath,it.name));}
function dlZip(p){location.href='/api/zip?path='+encodeURIComponent(p);}
function delItemIdx(idx){const it=visibleItems[idx];if(it)delItem(joinP(curPath,it.name),it.name);}

async function uploadFiles(files){
  if(!files||!files.length)return;
  const prog=document.getElementById('upProg'),bar=document.getElementById('upBar'),stat=document.getElementById('upStat');
  prog.style.display='block';
  for(let i=0;i<files.length;i++){
    const f=files[i];
    stat.textContent='Uploading ('+(i+1)+'/'+files.length+'): '+f.name;
    await new Promise((res,rej)=>{
      const xhr=new XMLHttpRequest();
      xhr.open('POST','/api/upload?path='+encodeURIComponent(curPath)+'&name='+encodeURIComponent(f.name));
      xhr.upload.onprogress=e=>{if(e.lengthComputable)bar.style.width=Math.round(e.loaded*100/e.total)+'%';};
      xhr.onload=()=>xhr.status<300?res():rej();
      xhr.onerror=()=>rej();
      xhr.send(f);
    });
  }
  bar.style.width='100%';stat.textContent='Upload complete';
  setTimeout(()=>{prog.style.display='none';bar.style.width='0';stat.textContent='';},1800);
  loadDir(curPath);
}

async function mkDir(){
  const name=prompt('New folder name:');
  if(!name||!name.trim())return;
  await fetch('/api/mkdir',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({path:curPath,name:name.trim()})});
  loadDir(curPath);
}

async function delItem(p,n){
  if(!confirm('Delete '+n+'?'))return;
  await fetch('/api/delete',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({path:p})});
  loadDir(curPath);
}

async function openPreview(full,name,ext){
  const raw='/api/raw?path='+encodeURIComponent(full);
  const dl='/api/download?path='+encodeURIComponent(full);
  document.getElementById('pTitle').textContent=name;
  document.getElementById('pDl').href=dl;
  const b=document.getElementById('pBody');
  if(['jpg','jpeg','png','webp','gif'].includes(ext)){b.innerHTML='<img src="'+raw+'">';}
  else if(['mp4','webm','mov'].includes(ext)){b.innerHTML='<video controls autoplay src="'+raw+'"></video>';}
  else if(['mp3','m4a','wav','ogg','flac','aac','opus'].includes(ext)){b.innerHTML='<audio controls autoplay style="width:100%" src="'+raw+'"></audio>';}
  else if(ext==='pdf'){b.innerHTML='<iframe src="'+raw+'" style="width:100%;height:68vh;border:0;border-radius:12px"></iframe>';}
  else if(['txt','md','json','log','csv','xml','lrc'].includes(ext)){const t=await (await fetch(raw)).text();b.innerHTML='<pre>'+esc(t.slice(0,120000))+'</pre>';}
  else{location.href=dl;return;}
  document.getElementById('previewModal').style.display='flex';
}
function closePreview(){document.getElementById('previewModal').style.display='none';document.getElementById('pBody').innerHTML='';}
async function doLogout(){await fetch('/api/logout',{method:'POST'});location.reload();}
init();
</script>"""

    private class BoundedInputStream(
        private val base: InputStream,
        private var remaining: Long
    ) : InputStream() {
        private var pushBuf: ByteArray? = null
        private var pushOff = 0
        private var pushLen = 0

        fun pushBack(src: ByteArray, off: Int, len: Int) {
            if (len <= 0) return
            pushBuf = src.copyOfRange(off, off + len)
            pushOff = 0
            pushLen = len
        }

        override fun read(): Int {
            val pb = pushBuf
            if (pb != null && pushOff < pushLen) {
                return pb[pushOff++].toInt() and 0xFF
            }
            if (remaining <= 0L) return -1
            val b = base.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val pb = pushBuf
            if (pb != null && pushOff < pushLen) {
                val n = minOf(len, pushLen - pushOff)
                System.arraycopy(pb, pushOff, b, off, n)
                pushOff += n
                if (pushOff >= pushLen) pushBuf = null
                return n
            }
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val r = base.read(b, off, toRead)
            if (r > 0) remaining -= r
            return r
        }
    }

    private object NullOutputStream : OutputStream() {
        override fun write(b: Int) {}
        override fun write(b: ByteArray, off: Int, len: Int) {}
    }
}

private object SelfSignedCertHelper {
    fun createSslContext(localIp: String): Pair<SSLContext, String> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()

        val now = System.currentTimeMillis()
        val serial = BigInteger(63, SecureRandom()).max(BigInteger.ONE)
        val algId = seq(
            oid("1.2.840.113549.1.1.11"), // sha256WithRSAEncryption
            byteArrayOf(0x05, 0x00) // NULL
        )
        val name = seq(
            set(seq(oid("2.5.4.3"), utf8("Glimpse Local Share"))),
            set(seq(oid("2.5.4.10"), utf8("Glimpse")))
        )
        val validity = seq(
            utcTime(now - 86_400_000L),
            utcTime(now + 365L * 86_400_000L)
        )

        val sanItems = ArrayList<ByteArray>().apply {
            add(tlv(0x82, "localhost".toByteArray(StandardCharsets.US_ASCII)))
            add(tlv(0x82, "glimpse.local".toByteArray(StandardCharsets.US_ASCII)))
            add(tlv(0x87, byteArrayOf(127, 0, 0, 1)))
            try {
                if (localIp != "0.0.0.0" && localIp.isNotBlank()) {
                    val addr = InetAddress.getByName(localIp)
                    if (addr is Inet4Address) {
                        add(tlv(0x87, addr.address))
                    }
                }
            } catch (_: Exception) {}
        }

        val basicConstraints = seq(
            oid("2.5.29.19"),
            byteArrayOf(0x01, 0x01, 0xFF.toByte()),
            octet(seq())
        )
        val keyUsage = seq(
            oid("2.5.29.15"),
            byteArrayOf(0x01, 0x01, 0xFF.toByte()),
            octet(bitString(byteArrayOf(0xA0.toByte()), 5))
        )
        val extKeyUsage = seq(
            oid("2.5.29.37"),
            octet(seq(oid("1.3.6.1.5.5.7.3.1")))
        )
        val sanExt = seq(
            oid("2.5.29.17"),
            octet(seq(*sanItems.toTypedArray()))
        )

        val tbsCert = seq(
            tlv(0xA0, integer(BigInteger.valueOf(2))),
            integer(serial),
            algId,
            name,
            validity,
            name,
            kp.public.encoded,
            tlv(0xA3, seq(basicConstraints, keyUsage, extKeyUsage, sanExt))
        )

        val sig = Signature.getInstance("SHA256withRSA").run {
            initSign(kp.private)
            update(tbsCert)
            sign()
        }

        val certDer = seq(tbsCert, algId, bitString(sig, 0))
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate

        val pass = "glimpse_tls".toCharArray()
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("glimpse", kp.private, pass, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, pass)
        }
        val ctx = SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, SecureRandom())
        }

        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        val fp = digest.take(8).joinToString(":") { "%02X".format(it) }
        return ctx to fp
    }

    private fun tlv(tag: Int, value: ByteArray): ByteArray {
        val len = value.size
        val lenBytes = when {
            len < 0x80 -> byteArrayOf(len.toByte())
            len <= 0xFF -> byteArrayOf(0x81.toByte(), len.toByte())
            else -> byteArrayOf(0x82.toByte(), ((len shr 8) and 0xFF).toByte(), (len and 0xFF).toByte())
        }
        return byteArrayOf(tag.toByte()) + lenBytes + value
    }

    private fun seq(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) out.write(p)
        return tlv(0x30, out.toByteArray())
    }

    private fun set(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) out.write(p)
        return tlv(0x31, out.toByteArray())
    }

    private fun octet(v: ByteArray): ByteArray = tlv(0x04, v)
    private fun integer(v: BigInteger): ByteArray = tlv(0x02, v.toByteArray())
    private fun utf8(s: String): ByteArray = tlv(0x0C, s.toByteArray(StandardCharsets.UTF_8))

    private fun bitString(v: ByteArray, unusedBits: Int): ByteArray =
        tlv(0x03, byteArrayOf(unusedBits.toByte()) + v)

    private fun utcTime(ms: Long): ByteArray {
        val sdf = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return tlv(0x17, sdf.format(Date(ms)).toByteArray(StandardCharsets.US_ASCII))
    }

    private fun oid(dotForm: String): ByteArray {
        val nums = dotForm.split('.').map { it.toInt() }
        val out = ByteArrayOutputStream()
        out.write(nums[0] * 40 + nums[1])
        for (i in 2 until nums.size) {
            var v = nums[i]
            val stack = ArrayList<Int>()
            stack.add(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                stack.add((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            for (j in stack.lastIndex downTo 0) {
                out.write(stack[j])
            }
        }
        return tlv(0x06, out.toByteArray())
    }
}

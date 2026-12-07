package com.glimpse.files.data

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

enum class InstallApkOutcome {
    LaunchedInstaller,
    NeedsUnknownSourcesPermission,
    Failed
}

object AppUpdateManager {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/DhruvilGovani/Glimpse/releases/latest"
    private const val ALL_RELEASES_API =
        "https://api.github.com/repos/DhruvilGovani/Glimpse/releases?per_page=100"

    fun getInstalledVersion(ctx: Context): Pair<String, Long> {
        return try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            val vName = pi.versionName?.trim().takeUnless { it.isNullOrEmpty() } ?: "2.0"
            val vCode = if (Build.VERSION.SDK_INT >= 28) {
                pi.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }
            vName to vCode
        } catch (_: Throwable) {
            "2.0" to 1L
        }
    }

    fun hasInternet(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (Build.VERSION.SDK_INT >= 23) {
                val network = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(network) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        return cleaned.split('.').mapNotNull { seg ->
            seg.filter { it.isDigit() }.toIntOrNull()
        }
    }

    fun isNewerVersion(remoteTag: String, installedVersionName: String, installedVersionCode: Long): Boolean {
        val remoteParts = parseVersionParts(remoteTag)
        val localParts = parseVersionParts(installedVersionName)
        if (remoteParts.isEmpty()) return false

        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }

        // If numeric version parts are identical (e.g., 2.0.50 vs 2.0.50), check run number vs versionCode
        if (remoteParts.size >= 3 && installedVersionCode > 0L) {
            val remoteBuild = remoteParts.last().toLong()
            if (remoteBuild > installedVersionCode && localParts.size < 3) {
                return true
            }
        }
        return false
    }

    suspend fun fetchLatestRelease(): Result<AppReleaseInfo> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Glimpse-Android")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("GitHub returned HTTP $code"))
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            if (tagName.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Release tag missing"))
            }
            val versionName = tagName.removePrefix("v").removePrefix("V")
            val releaseName = json.optString("name", tagName).trim().ifEmpty { tagName }
            val changelog = json.optString("body", "").trim()
            val htmlUrl = json.optString("html_url", "https://github.com/DhruvilGovani/Glimpse/releases").trim()
            val publishedAt = json.optString("published_at", "").trim()

            var apkUrl = ""
            var apkName = "Glimpse.apk"
            var apkSize = 0L
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                        apkUrl = url
                        apkName = name
                        apkSize = asset.optLong("size", 0L)
                        if (name.equals("Glimpse.apk", ignoreCase = true)) break
                    }
                }
            }
            if (apkUrl.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No APK found in latest release"))
            }

            Result.success(
                AppReleaseInfo(
                    tagName = tagName,
                    versionName = versionName,
                    releaseName = releaseName,
                    changelog = changelog,
                    apkUrl = apkUrl,
                    apkName = apkName,
                    apkSizeBytes = apkSize,
                    htmlUrl = htmlUrl,
                    publishedAt = publishedAt
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun openConnectionFollowingRedirects(urlStr: String): HttpURLConnection {
        var currentUrl = urlStr
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Glimpse-Android")
                setRequestProperty("Accept", "application/octet-stream")
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrEmpty()) {
                    throw IllegalStateException("Redirect missing Location")
                }
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun resolveUpdateTargetFile(ctx: Context, versionName: String): File {
        val safeVer = versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val fileName = "Glimpse-$safeVer.apk"
        // Prefer internal cacheDir if FileProvider exposes it; otherwise Download folder
        val cacheCandidate = File(ctx.cacheDir, fileName)
        return try {
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", cacheCandidate)
            // Clean older cached update APKs
            ctx.cacheDir.listFiles()?.forEach { old ->
                if (old.name.startsWith("Glimpse-") && old.name.endsWith(".apk") && old.name != fileName) {
                    old.delete()
                }
            }
            cacheCandidate
        } catch (_: Exception) {
            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            dlDir.mkdirs()
            File(dlDir, fileName)
        }
    }

    suspend fun downloadReleaseApk(
        ctx: Context,
        release: AppReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        val targetFile = resolveUpdateTargetFile(ctx, release.versionName)
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        try {
            conn = openConnectionFollowingRedirects(release.apkUrl)
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Download failed (HTTP $code)"))
            }
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastReportMs = 0L
            val buf = ByteArray(16 * 1024)

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 80L || (total > 0L && downloaded >= total)) {
                            lastReportMs = now
                            onProgress(downloaded, total)
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(downloaded, maxOf(total, downloaded))
            Result.success(targetFile)
        } catch (e: Exception) {
            try { tempFile.delete() } catch (_: Exception) {}
            Result.failure(e)
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    fun canInstallPackages(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 26) {
            ctx.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openUnknownSourcesSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            } catch (_: Exception) {}
        }
    }

    fun installApk(ctx: Context, apkFile: File): InstallApkOutcome {
        if (!apkFile.isFile) return InstallApkOutcome.Failed
        if (!canInstallPackages(ctx)) {
            openUnknownSourcesSettings(ctx)
            return InstallApkOutcome.NeedsUnknownSourcesPermission
        }
        return try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            InstallApkOutcome.LaunchedInstaller
        } catch (_: Exception) {
            InstallApkOutcome.Failed
        }
    }

    fun formatDownloadCount(count: Long): String {
        val safe = count.coerceAtLeast(0L)
        return when {
            safe >= 1_000_000L -> String.format("%.1fM", safe / 1_000_000.0).replace(".0M", "M")
            safe >= 10_000L -> "${safe / 1_000L}K"
            safe >= 1_000L -> String.format("%.1fK", safe / 1_000.0).replace(".0K", "K")
            else -> safe.toString()
        }
    }

    suspend fun fetchTotalDownloads(): Result<Long> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(ALL_RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Glimpse-Android")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("GitHub returned HTTP $code"))
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val releases = JSONArray(body)
            var total = 0L
            for (i in 0 until releases.length()) {
                val rel = releases.optJSONObject(i) ?: continue
                val assets = rel.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    total += asset.optLong("download_count", 0L).coerceAtLeast(0L)
                }
            }
            Result.success(total)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }
}

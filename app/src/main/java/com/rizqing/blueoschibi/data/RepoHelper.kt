package com.rizqing.blueoschibi.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.rizqing.blueoschibi.BuildConfig
import com.rizqing.blueoschibi.MainActivity
import com.rizqing.blueoschibi.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

data class RemoteChibiModel(
    val displayName: String,
    val fileName: String,
    val sizeBytes: Long,
    val downloadUrl: String,
)

data class OtaReleaseInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val isUpdateAvailable: Boolean,
)

object RepoHelper {
    val APP_VERSION_NAME: String get() = BuildConfig.VERSION_NAME
    val APP_VERSION_CODE: Int get() = BuildConfig.VERSION_CODE
    const val MODELS_REPO_URL = "https://github.com/lihaohong6/BlueArchiveModels"
    private const val MODELS_API = "https://api.github.com/repos/lihaohong6/BlueArchiveModels/contents"
    private const val RELEASES_LATEST_API = "https://api.github.com/repos/rizqingmy/blueos-chibi-coui/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/rizqingmy/blueos-chibi-coui/releases?per_page=1"

    private fun openGet(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "BA-Companion-Android")
        }

    suspend fun fetchBlueArchiveModels(): Result<List<RemoteChibiModel>> = withContext(Dispatchers.IO) {
        runCatching {
            val apiResult = runCatching {
                val conn = openGet(MODELS_API)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) error("GitHub returned HTTP $code")
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val arr = JSONArray(body)
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            if (obj.optString("type") != "file") continue
                            val name = obj.optString("name")
                            if (!name.endsWith(".glb", ignoreCase = true)) continue
                            val dl = obj.optString("download_url")
                            if (dl.isBlank()) continue
                            add(
                                RemoteChibiModel(
                                    displayName = name.removeSuffix(".glb").replace('_', ' '),
                                    fileName = name,
                                    sizeBytes = obj.optLong("size", 0L),
                                    downloadUrl = dl,
                                ),
                            )
                        }
                    }.sortedBy { it.displayName.lowercase() }
                } finally {
                    conn.disconnect()
                }
            }
            apiResult.getOrElse { apiErr ->
                AppLogger.w("REPO", "GitHub API models fetch failed (${apiErr.message}); using web fallback")
                fetchBlueArchiveModelsFromWeb()
            }
        }
    }

    private fun fetchBlueArchiveModelsFromWeb(): List<RemoteChibiModel> {
        val conn = (URL(MODELS_REPO_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*")
            setRequestProperty("User-Agent", "BA-Companion-Android")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) error("GitHub web returned HTTP $code")
            val html = conn.inputStream.bufferedReader().use { it.readText() }
            val regex = Regex("""/lihaohong6/BlueArchiveModels/blob/([^/]+)/([^"\\]+\.glb)""", RegexOption.IGNORE_CASE)
            val seen = HashSet<String>()
            val list = ArrayList<RemoteChibiModel>()
            for (m in regex.findAll(html)) {
                val branch = m.groupValues[1]
                val encodedName = m.groupValues[2]
                val fileName = runCatching { URLDecoder.decode(encodedName, "UTF-8") }.getOrDefault(encodedName)
                if (!seen.add(fileName)) continue
                val rawUrl = "https://raw.githubusercontent.com/lihaohong6/BlueArchiveModels/$branch/$encodedName"
                list += RemoteChibiModel(
                    displayName = fileName.removeSuffix(".glb").removeSuffix(".GLB").replace('_', ' '),
                    fileName = fileName,
                    sizeBytes = 0L,
                    downloadUrl = rawUrl,
                )
            }
            if (list.isEmpty()) error("No .glb models found on GitHub")
            AppLogger.i("REPO", "Loaded ${list.size} models via GitHub web fallback")
            list.sortedBy { it.displayName.lowercase() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadModel(
        ctx: Context,
        model: RemoteChibiModel,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = model.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val dest = File(ChibiPrefs.chibiDir(ctx), safeName)
            val tmp = File(ChibiPrefs.chibiDir(ctx), "$safeName.part")
            val conn = openGet(model.downloadUrl)
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("Download failed (HTTP $code)")
                val total = conn.contentLengthLong.takeIf { it > 0L } ?: model.sizeBytes
                var copied = 0L
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            copied += n
                            if (total > 0L) onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                onProgress(1f)
                dest
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun checkLatestOta(): Result<OtaReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            AppLogger.i("OTA", "Checking GitHub Releases: $RELEASES_LATEST_API (current=${BuildConfig.VERSION_NAME})")
            val relJson = fetchReleaseJson(RELEASES_LATEST_API) ?: fetchFirstReleaseFromList()
            if (relJson == null) {
                AppLogger.w("OTA", "No release found on GitHub")
                return@runCatching null
            }
            val tag = relJson.optString("tag_name")
            if (tag.isBlank()) {
                AppLogger.w("OTA", "Release JSON missing tag_name")
                return@runCatching null
            }
            val assets = relJson.optJSONArray("assets") ?: JSONArray()
            var apkName = ""
            var apkUrl = ""
            var apkSize = 0L
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkName = name
                    apkUrl = a.optString("browser_download_url")
                    apkSize = a.optLong("size", 0L)
                    break
                }
            }
            val isNewer = isNewerVersion(tag, BuildConfig.VERSION_NAME)
            AppLogger.i(
                "OTA",
                "Latest tag=$tag isNewer=$isNewer apk=${apkName.ifBlank { "none" }} size=$apkSize",
            )
            OtaReleaseInfo(
                tagName = tag,
                title = relJson.optString("name").ifBlank { tag },
                notes = relJson.optString("body").trim(),
                apkName = apkName,
                apkUrl = apkUrl,
                apkSizeBytes = apkSize,
                htmlUrl = relJson.optString("html_url", "https://github.com/rizqingmy/blueos-chibi-coui/releases"),
                isUpdateAvailable = isNewer,
            )
        }.onFailure { err ->
            AppLogger.e("OTA", "OTA check failed: ${err.message}", err)
        }
    }

    private fun fetchReleaseJson(url: String): JSONObject? {
        val conn = openGet(url)
        return try {
            val code = conn.responseCode
            AppLogger.i("OTA", "GET $url -> HTTP $code")
            if (code == 404) return null
            if (code !in 200..299) error("HTTP $code")
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchFirstReleaseFromList(): JSONObject? {
        val conn = openGet(RELEASES_LIST_API)
        return try {
            val code = conn.responseCode
            AppLogger.i("OTA", "Fallback GET $RELEASES_LIST_API -> HTTP $code")
            if (code !in 200..299) return null
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            if (arr.length() > 0) arr.getJSONObject(0) else null
        } finally {
            conn.disconnect()
        }
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val rClean = remoteTag.trim().removePrefix("v").removePrefix("V")
        val cClean = currentVersion.trim().removePrefix("v").removePrefix("V")
        val rParts = rClean.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val cParts = cClean.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val rTuple = Triple(rParts.getOrElse(0) { 0 }, rParts.getOrElse(1) { 0 }, rParts.getOrElse(2) { 0 })
        val cTuple = Triple(cParts.getOrElse(0) { 0 }, cParts.getOrElse(1) { 0 }, cParts.getOrElse(2) { 0 })
        if (rTuple.first != cTuple.first) return rTuple.first > cTuple.first
        if (rTuple.second != cTuple.second) return rTuple.second > cTuple.second
        return rTuple.third > cTuple.third
    }

    suspend fun downloadOtaApk(
        ctx: Context,
        release: OtaReleaseInfo,
        onProgress: (progress: Float, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (release.apkUrl.isBlank()) error("No APK asset attached to ${release.tagName}")
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
            val outApk = File(dir, "ba_companion_update.apk")
            val tmp = File(dir, "ba_companion_update.apk.part")
            AppLogger.i("OTA", "Downloading APK from ${release.apkUrl} -> ${outApk.absolutePath}")
            val conn = openGet(release.apkUrl)
            try {
                val code = conn.responseCode
                AppLogger.i("OTA", "APK download HTTP $code")
                if (code !in 200..299) error("APK download failed (HTTP $code)")
                val total = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
                var copied = 0L
                var lastLoggedPct = -1
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            copied += n
                            val pct = if (total > 0L) (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            onProgress(pct, copied, total)
                            val pctInt = (pct * 100).toInt()
                            if (total > 0L && pctInt / 25 > lastLoggedPct / 25) {
                                lastLoggedPct = pctInt
                                AppLogger.i("OTA", "Download progress: $pctInt% ($copied / $total bytes)")
                            }
                        }
                    }
                }
                if (outApk.exists()) outApk.delete()
                if (!tmp.renameTo(outApk)) {
                    tmp.copyTo(outApk, overwrite = true)
                    tmp.delete()
                }
                onProgress(1f, copied, if (total > 0L) total else copied)
                AppLogger.i("OTA", "APK download complete: ${outApk.length()} bytes")
                outApk
            } catch (t: Throwable) {
                tmp.delete()
                AppLogger.e("OTA", "APK download error: ${t.message}", t)
                throw t
            } finally {
                conn.disconnect()
            }
        }
    }

    fun launchApkInstaller(ctx: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()) {
            AppLogger.w("OTA", "canRequestPackageInstalls()=false; opening unknown app sources settings")
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${ctx.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(permIntent)
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apkFile)
        AppLogger.i("OTA", "Launching APK installer: uri=$uri file=${apkFile.absolutePath} (${apkFile.length()} bytes)")
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(installIntent)
    }

    fun notifyUpdateIfNew(ctx: Context, release: OtaReleaseInfo) {
        if (!release.isUpdateAvailable) return
        val cfg = ChibiPrefs.load(ctx)
        if (cfg.dismissedOtaTag == release.tagName) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val prefs = ctx.applicationContext.getSharedPreferences("blueos_chibi_prefs", Context.MODE_PRIVATE)
        val lastTag = prefs.getString("last_notified_ota_tag", "") ?: ""
        if (lastTag == release.tagName) return
        prefs.edit().putString("last_notified_ota_tag", release.tagName).apply()

        val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "blueos_chibi_updates"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            mgr.createNotificationChannel(
                NotificationChannel(channelId, "App Updates", NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val pi = PendingIntent.getActivity(
            ctx,
            1091,
            Intent(ctx, MainActivity::class.java).apply {
                putExtra("open_ota", true)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val preview = release.notes.lineSequence().firstOrNull { it.isNotBlank() }?.take(90)
            ?: "Tap to download and install the new update."
        val notif = NotificationCompat.Builder(ctx, channelId)
            .setSmallIcon(R.drawable.ic_chibi_notif)
            .setContentTitle(ctx.getString(R.string.ota_update_title, release.tagName))
            .setContentText(preview)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .addAction(0, ctx.getString(R.string.ota_update_action), pi)
            .build()
        mgr.notify(1091, notif)
    }
}

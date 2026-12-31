package com.rendimax.app.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.rendimax.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val latestTag: String,
    val title: String,
    val apkUrl: String?,
    val htmlUrl: String,
    val isNewer: Boolean
)

/**
 * Auto-actualizador ligero desde GitHub Releases (`xrst15regedit/rendimax`).
 * Si el repositorio es público descarga e instala el APK directo con FileProvider;
 * si es privado o requiere navegador, abre la página oficial de Releases.
 */
object AppUpdater {
    const val RELEASES_PAGE = "https://github.com/xrst15regedit/rendimax/releases"
    private const val LATEST_API = "https://api.github.com/repos/xrst15regedit/rendimax/releases/latest"

    fun isVersionNewer(remoteTag: String, currentVersion: String): Boolean {
        val r = remoteTag.trimStart('v', 'V').split('.').map { it.toIntOrNull() ?: 0 }
        val c = currentVersion.trimStart('v', 'V').split('.').map { it.toIntOrNull() ?: 0 }
        val n = maxOf(r.size, c.size)
        for (i in 0 until n) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    suspend fun checkLatest(): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(LATEST_API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "VORTEX-Android/${BuildConfig.VERSION_NAME}")
            }
            if (conn.responseCode != 200) return@withContext null
            val body = conn.inputStream.bufferedReader().readText()
            val j = JSONObject(body)
            val tag = j.optString("tag_name", "")
            val name = j.optString("name", tag)
            val htmlUrl = j.optString("html_url", RELEASES_PAGE)
            var apkUrl: String? = null
            val assets = j.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val dl = a.optString("browser_download_url", "")
                    if (dl.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = dl
                        break
                    }
                }
            }
            UpdateInfo(
                latestTag = tag,
                title = name,
                apkUrl = apkUrl,
                htmlUrl = htmlUrl,
                isNewer = isVersionNewer(tag, BuildConfig.VERSION_NAME)
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadAndInstall(ctx: Context, apkUrl: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(dir, "VORTEX-update.apk")
            val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "VORTEX-Android/${BuildConfig.VERSION_NAME}")
            }
            if (conn.responseCode !in 200..299) return@withContext false
            conn.inputStream.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openReleasesPage(ctx: Context, url: String = RELEASES_PAGE) {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

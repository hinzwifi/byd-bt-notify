package com.bydbtnotify.car

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class OtaReleaseInfo(
    val tagName: String,
    val downloadUrl: String,
    val assetApiUrl: String,
    val releaseNotes: String,
    val isNewer: Boolean
)

object GitHubOtaUpdater {
    private const val REPO = "hinzwifi/byd-bt-notify"
    private const val ASSET_NAME = "car-app-release.apk"

    suspend fun checkLatest(currentVersion: String, githubToken: String = ""): Result<OtaReleaseInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("https://api.github.com/repos/$REPO/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "BydBtNotify-Car")
                    if (githubToken.isNotBlank()) {
                        setRequestProperty("Authorization", "Bearer ${githubToken.trim()}")
                    }
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        val hint = if (code == 404) " (Private repo? Add GitHub token or make repo public)" else ""
                        throw IllegalStateException("GitHub HTTP $code$hint")
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val tag = json.optString("tag_name", "")
                    val notes = json.optString("body", "")
                    val assets = json.optJSONArray("assets")
                    var browserUrl = ""
                    var apiUrl = ""
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            if (a.optString("name") == ASSET_NAME) {
                                browserUrl = a.optString("browser_download_url", "")
                                apiUrl = a.optString("url", "")
                                break
                            }
                        }
                    }
                    if (browserUrl.isBlank() && apiUrl.isBlank()) {
                        throw IllegalStateException("$ASSET_NAME not found in $tag")
                    }
                    OtaReleaseInfo(
                        tagName = tag,
                        downloadUrl = browserUrl,
                        assetApiUrl = apiUrl,
                        releaseNotes = notes,
                        isNewer = isNewerVersion(tag, currentVersion)
                    )
                } finally {
                    conn.disconnect()
                }
            }
        }

    suspend fun downloadAndInstall(context: Context, info: OtaReleaseInfo, githubToken: String = ""): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetUrl = if (githubToken.isNotBlank() && info.assetApiUrl.isNotBlank()) {
                    info.assetApiUrl
                } else {
                    info.downloadUrl
                }
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    setRequestProperty("User-Agent", "BydBtNotify-Car")
                    if (githubToken.isNotBlank()) {
                        setRequestProperty("Accept", "application/octet-stream")
                        setRequestProperty("Authorization", "Bearer ${githubToken.trim()}")
                    }
                }
                val outDir = File(context.cacheDir, "ota").apply { mkdirs() }
                val apkFile = File(outDir, ASSET_NAME)
                try {
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("Download HTTP ${conn.responseCode}")
                    }
                    conn.inputStream.use { input ->
                        FileOutputStream(apkFile).use { output ->
                            input.copyTo(output, bufferSize = 16_384)
                        }
                    }
                } finally {
                    conn.disconnect()
                }

                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(installIntent)
            }
        }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val r = remoteTag.trimStart('v', 'V').substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val c = currentVersion.trimStart('v', 'V').substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }
}

package com.bydbtnotify.car

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class OtaReleaseInfo(
    val tagName: String,
    val downloadUrl: String,
    val sha256Url: String,
    val releaseNotes: String,
    val isNewer: Boolean
)

object GitHubOtaUpdater {
    private const val REPO = "hinzwifi/byd-bt-notify"
    private const val ASSET_NAME = "car-app-release.apk"
    private const val SHA_ASSET_NAME = "car-app-release.apk.sha256"

    suspend fun checkLatest(currentVersion: String): Result<OtaReleaseInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("https://api.github.com/repos/$REPO/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "BydBtNotify-Car")
                }
                try {
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("GitHub HTTP ${conn.responseCode}")
                    }
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    val tag = json.optString("tag_name", "")
                    val notes = json.optString("body", "")
                    val assets = json.optJSONArray("assets")
                    var apkUrl = ""
                    var shaUrl = ""
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            when (a.optString("name")) {
                                ASSET_NAME -> apkUrl = a.optString("browser_download_url", "")
                                SHA_ASSET_NAME -> shaUrl = a.optString("browser_download_url", "")
                            }
                        }
                    }
                    if (apkUrl.isBlank()) throw IllegalStateException("$ASSET_NAME not found in $tag")
                    OtaReleaseInfo(tag, apkUrl, shaUrl, notes, isNewerVersion(tag, currentVersion))
                } finally {
                    conn.disconnect()
                }
            }
        }

    suspend fun downloadAndInstall(context: Context, info: OtaReleaseInfo): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val expectedSha = if (info.sha256Url.isNotBlank()) fetchText(info.sha256Url)?.trim()?.substringBefore(' ')?.lowercase() else null
                val outDir = File(context.cacheDir, "ota").apply { mkdirs() }
                val apkFile = File(outDir, ASSET_NAME)
                val conn = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    setRequestProperty("User-Agent", "BydBtNotify-Car")
                }
                try {
                    if (conn.responseCode !in 200..299) throw IllegalStateException("Download HTTP ${conn.responseCode}")
                    conn.inputStream.use { input ->
                        FileOutputStream(apkFile).use { output -> input.copyTo(output, 16_384) }
                    }
                } finally {
                    conn.disconnect()
                }

                if (!expectedSha.isNullOrBlank()) {
                    val actualSha = sha256File(apkFile)
                    if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                        apkFile.delete()
                        throw SecurityException("APK SHA-256 verification failed!")
                    }
                }

                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                context.startActivity(
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                )
            }
        }

    private fun fetchText(url: String): String? = runCatching {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "BydBtNotify-Car")
        }
        try {
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16_384)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val r = remoteTag.trimStart('v', 'V').substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val c = currentVersion.trimStart('v', 'V').substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, c.size)) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }
}

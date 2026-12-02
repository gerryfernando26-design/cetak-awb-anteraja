package id.anteraja.cetakawb

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object AppUpdater {

    private const val GITHUB_OWNER = "gerryfernando26-design"
    private const val GITHUB_REPO = "cetak-awb-anteraja"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    private const val RELEASES_LIST_API =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=5"

    data class ReleaseInfo(
        val tagName: String,
        val title: String,
        val notes: String,
        val apkDownloadUrl: String?,
        val apkFileName: String?,
        val apkSizeBytes: Long,
        val htmlUrl: String
    )

    private var pendingInstallApkFile: File? = null

    fun resumePendingInstallIfPermitted(activity: Activity) {
        val apkFile = pendingInstallApkFile ?: return
        if (!apkFile.exists()) {
            pendingInstallApkFile = null
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            activity.packageManager.canRequestPackageInstalls()
        ) {
            pendingInstallApkFile = null
            launchApkInstaller(activity, apkFile)
        }
    }

    fun checkForUpdates(
        activity: Activity,
        scope: CoroutineScope,
        manualCheck: Boolean,
        onCheckComplete: ((hasUpdate: Boolean, isLatest: Boolean) -> Unit)? = null
    ) {
        if (manualCheck) {
            Toast.makeText(
                activity,
                "Memeriksa pembaruan...",
                Toast.LENGTH_SHORT
            ).show()
        }

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                fetchLatestRelease()
            }

            if (activity.isFinishing || activity.isDestroyed) return@launch

            result.onSuccess { release ->
                if (release == null) {
                    onCheckComplete?.invoke(false, true)
                    if (manualCheck) {
                        Toast.makeText(
                            activity,
                            "Aplikasi Anda Terbaru",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return@onSuccess
                }

                val (currentCode, currentName) = getInstalledVersion(activity)
                if (isRemoteNewer(release, currentCode, currentName)) {
                    onCheckComplete?.invoke(true, false)
                    showUpdateAvailableDialog(activity, scope, release, currentName, currentCode)
                } else {
                    onCheckComplete?.invoke(false, true)
                    if (manualCheck) {
                        Toast.makeText(
                            activity,
                            "Aplikasi Anda Terbaru",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }.onFailure { err ->
                onCheckComplete?.invoke(false, false)
                if (manualCheck) {
                    Toast.makeText(
                        activity,
                        err.message ?: "Gagal memeriksa pembaruan.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun getInstalledVersion(context: Context): Pair<Long, String> {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
            val name = pInfo.versionName ?: "6.2"
            Pair(code, name)
        } catch (_: Exception) {
            Pair(10L, "6.2")
        }
    }

    private fun fetchLatestRelease(): Result<ReleaseInfo?> {
        return try {
            val latestResponse = httpGetString(LATEST_RELEASE_API)
            val releaseJson = if (latestResponse != null) {
                JSONObject(latestResponse)
            } else {
                val listResponse = httpGetString(RELEASES_LIST_API)
                    ?: return Result.success(null)
                val arr = JSONArray(listResponse)
                if (arr.length() == 0) {
                    return Result.success(null)
                }
                arr.getJSONObject(0)
            }

            val tagName = releaseJson.optString("tag_name", "").trim()
            val title = releaseJson.optString("name", tagName).trim().ifEmpty { tagName }
            val notes = releaseJson.optString("body", "").trim()
            val htmlUrl = releaseJson.optString(
                "html_url",
                "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"
            )

            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize = 0L

            val assets = releaseJson.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkName = name
                        apkUrl = asset.optString("browser_download_url", "")
                        apkSize = asset.optLong("size", 0L)
                        break
                    }
                }
            }

            Result.success(
                ReleaseInfo(
                    tagName = tagName,
                    title = title,
                    notes = notes,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeBytes = apkSize,
                    htmlUrl = htmlUrl
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception("Gagal terhubung ke server update: ${e.message}"))
        }
    }

    private fun httpGetString(urlString: String): String? {
        var currentUrl = urlString
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 12000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "CETAK-AWB-Android-Updater")
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: return null
                currentUrl = URL(URL(currentUrl), loc).toString()
                redirects++
                conn.disconnect()
                continue
            }
            if (code == 404) {
                conn.disconnect()
                return null
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw Exception("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            return body
        }
        return null
    }

    private fun isRemoteNewer(
        release: ReleaseInfo,
        currentCode: Long,
        currentName: String
    ): Boolean {
        val combinedText = "${release.tagName} ${release.title} ${release.notes}"
        val buildRegex = Regex("(?:build|b)\\s*[:=\\-]?\\s*(\\d+)", RegexOption.IGNORE_CASE)
        val remoteBuild = buildRegex.find(combinedText)?.groupValues?.getOrNull(1)?.toLongOrNull()

        val remoteSemVer = extractSemVerParts(release.tagName).ifEmpty {
            extractSemVerParts(release.title)
        }
        val currentSemVer = extractSemVerParts(currentName)

        if (remoteSemVer.isNotEmpty() && currentSemVer.isNotEmpty()) {
            val cmp = compareSemVer(remoteSemVer, currentSemVer)
            if (cmp > 0) return true
            if (cmp < 0) return false
        }

        if (remoteBuild != null) {
            return remoteBuild > currentCode
        }

        return false
    }

    private fun extractSemVerParts(raw: String): List<Int> {
        val match = Regex("v?(\\d+(?:\\.\\d+)+)", RegexOption.IGNORE_CASE).find(raw)
            ?: return emptyList()
        return match.groupValues[1].split(".").mapNotNull { it.toIntOrNull() }
    }

    private fun compareSemVer(a: List<Int>, b: List<Int>): Int {
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    private fun showUpdateAvailableDialog(
        activity: Activity,
        scope: CoroutineScope,
        release: ReleaseInfo,
        currentName: String,
        currentCode: Long
    ) {
        val sizeText = if (release.apkSizeBytes > 0L) {
            val mb = release.apkSizeBytes / (1024.0 * 1024.0)
            String.format(" (%.1f MB)", mb)
        } else {
            ""
        }

        val message = buildString {
            append("Versi terpasang: v$currentName (Build $currentCode)\n")
            append("Versi terbaru: ${release.title}$sizeText\n")
            if (release.notes.isNotBlank()) {
                append("\nCatatan Pembaruan:\n")
                append(release.notes.take(450))
            }
        }

        AlertDialog.Builder(activity)
            .setTitle("Pembaruan Aplikasi Tersedia")
            .setMessage(message)
            .setPositiveButton("UPDATE SEKARANG") { _, _ ->
                val downloadUrl = release.apkDownloadUrl
                if (!downloadUrl.isNullOrBlank()) {
                    downloadAndInstallApk(
                        activity,
                        scope,
                        downloadUrl,
                        release.apkFileName ?: "CetakAWB-update.apk"
                    )
                } else {
                    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl))
                    activity.startActivity(browserIntent)
                }
            }
            .setNegativeButton("Nanti", null)
            .show()
    }

    private fun downloadAndInstallApk(
        activity: Activity,
        scope: CoroutineScope,
        apkUrl: String,
        fileName: String
    ) {
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 40, 56, 36)
        }

        val statusText = TextView(activity).apply {
            text = "Menyiapkan unduhan pembaruan..."
            textSize = 14f
            gravity = Gravity.START
        }

        val progressBar = ProgressBar(
            activity,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            isIndeterminate = true
            max = 100
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 24
            }
        }

        container.addView(statusText)
        container.addView(progressBar)

        val progressDialog = AlertDialog.Builder(activity)
            .setTitle("Mengunduh Pembaruan")
            .setView(container)
            .setCancelable(false)
            .create()

        progressDialog.show()

        scope.launch {
            val downloadResult = withContext(Dispatchers.IO) {
                downloadFileWithRedirects(activity, apkUrl, fileName) { downloaded, total ->
                    scope.launch(Dispatchers.Main) {
                        if (total > 0L) {
                            val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                            progressBar.isIndeterminate = false
                            progressBar.progress = pct
                            val dlMb = downloaded / (1024.0 * 1024.0)
                            val totMb = total / (1024.0 * 1024.0)
                            statusText.text = String.format(
                                "Mengunduh... %d%% (%.1f MB / %.1f MB)",
                                pct,
                                dlMb,
                                totMb
                            )
                        } else {
                            val dlMb = downloaded / (1024.0 * 1024.0)
                            statusText.text = String.format("Mengunduh... %.1f MB", dlMb)
                        }
                    }
                }
            }

            if (!activity.isFinishing && !activity.isDestroyed && progressDialog.isShowing) {
                progressDialog.dismiss()
            }

            downloadResult.onSuccess { apkFile ->
                installDownloadedApk(activity, apkFile)
            }.onFailure { err ->
                Toast.makeText(
                    activity,
                    err.message ?: "Gagal mengunduh file APK pembaruan.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun downloadFileWithRedirects(
        context: Context,
        startUrl: String,
        fileName: String,
        onProgress: (Long, Long) -> Unit
    ): Result<File> {
        return try {
            var currentUrl = startUrl
            var redirects = 0
            var activeConn: HttpURLConnection? = null

            while (redirects < 8) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "CETAK-AWB-Android-Updater")
                }
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location")
                        ?: return Result.failure(Exception("Redirect URL kosong saat mengunduh APK."))
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    conn.disconnect()
                    continue
                }
                if (code !in 200..299) {
                    conn.disconnect()
                    return Result.failure(Exception("Gagal mengunduh APK (HTTP $code)."))
                }
                activeConn = conn
                break
            }

            val conn = activeConn
                ?: return Result.failure(Exception("Terlalu banyak pengalihan saat mengunduh APK."))

            val totalBytes = conn.contentLengthLong
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { it.delete() }
            val outFile = File(updatesDir, fileName.ifBlank { "CetakAWB-update.apk" })

            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(8192)
                    var downloaded = 0L
                    var lastReport = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastReport >= 65536L || downloaded == totalBytes) {
                            lastReport = downloaded
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            conn.disconnect()

            if (!outFile.exists() || outFile.length() < 100_000L) {
                return Result.failure(Exception("File APK hasil unduhan tidak valid atau terpotong."))
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(Exception("Kesalahan unduhan: ${e.message}"))
        }
    }

    private fun installDownloadedApk(activity: Activity, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            pendingInstallApkFile = apkFile
            AlertDialog.Builder(activity)
                .setTitle("Izin Pasang Aplikasi Diperlukan")
                .setMessage("Aktifkan opsi 'Izinkan dari sumber ini' pada pengaturan berikutnya agar pembaruan CETAK AWB dapat dipasang.")
                .setPositiveButton("BUKA PENGATURAN") { _, _ ->
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")
                    )
                    activity.startActivity(settingsIntent)
                }
                .setNegativeButton("Batal") { _, _ ->
                    pendingInstallApkFile = null
                }
                .show()
            return
        }

        launchApkInstaller(activity, apkFile)
    }

    private fun launchApkInstaller(activity: Activity, apkFile: File) {
        try {
            val apkUri = FileProvider.getUriForFile(
                activity,
                "${activity.applicationContext.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(installIntent)
        } catch (e: Exception) {
            Toast.makeText(
                activity,
                "Gagal membuka pemasang APK: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

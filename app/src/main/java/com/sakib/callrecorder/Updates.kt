package com.sakib.callrecorder

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.pm.PackageManager
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/** A release on GitHub that is newer than this build. */
data class UpdateInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val pageUrl: String
)

/**
 * Checks GitHub for a newer release of this app. The repo is public, so the check needs no key.
 */
object Updates {
    private const val REPO = "zylisor/CallRecorder"
    private const val API = "https://api.github.com/repos/" + REPO + "/releases/latest"
    private const val UA = "CallRecorder-Android"

    /**
     * SHA-256 of the release signing certificate. The CI workflow checks the same value, and
     * [verifyDownload] refuses any APK that is signed with another key.
     */
    const val RELEASE_CERT_SHA256 = "c129013a7900c18906896c5e9ceffec1bedb6e45554643ccdf905442b9abfb2a"

    /** GitHub hosts the update files are allowed to come from. HTTPS only. */
    private fun allowedUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        if (uri.scheme != "https") return false
        val host = (uri.host ?: "").lowercase(Locale.US)
        return host == "github.com" || host == "api.github.com" || host.endsWith(".githubusercontent.com")
    }

    fun current(ctx: Context): String = AppInfo.version(ctx)

    /** True when version [a] is newer than version [b]. "1.5.0" is newer than "1.4.11". */
    fun isNewer(a: String, b: String): Boolean {
        val x = a.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }
            val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }

    /**
     * Returns the newer release, or null when this build is already the latest. Throws when the
     * phone is offline or GitHub cannot be reached.
     */
    suspend fun check(ctx: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val c = URL(API).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", UA)
        try {
            val code = c.responseCode
            if (code != 200) throw IOException("GitHub answered " + code)
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim().removePrefix("v")
            if (tag.isBlank() || !isNewer(tag, current(ctx))) return@withContext null
            val assets = json.optJSONArray("assets")
            var apk = ""
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk", true)) {
                        apk = a.optString("browser_download_url")
                        break
                    }
                }
            }
            UpdateInfo(
                version = tag,
                notes = json.optString("body").trim(),
                apkUrl = apk,
                pageUrl = json.optString("html_url")
            )
        } finally {
            c.disconnect()
        }
    }

    /** Downloads the release APK into the app cache. [onProgress] gets 0..100, or -1 if unknown. */
    suspend fun download(ctx: Context, info: UpdateInfo, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            if (info.apkUrl.isBlank()) throw IOException("This release has no APK file")
            if (!allowedUrl(info.apkUrl)) throw IOException("The update link is not a GitHub HTTPS link")
            val dir = File(ctx.cacheDir, "updates")
            dir.mkdirs()
            val out = File(dir, "CallRecorder-" + info.version + ".apk")
            val part = File(out.path + ".part")
            try {
                val c = URL(info.apkUrl).openConnection() as HttpURLConnection
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("User-Agent", UA)
                try {
                    val code = c.responseCode
                    if (code != 200) throw IOException("Download failed (" + code + ")")
                    val total = c.contentLengthLong
                    var done = 0L
                    c.inputStream.use { input ->
                        part.outputStream().use { sink ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                sink.write(buf, 0, n)
                                done += n
                                if (total > 0) onProgress(((done * 100) / total).toInt())
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
                if (part.length() < 1024 * 1024) throw IOException("The downloaded file is too small")
                if (out.exists()) out.delete()
                if (!part.renameTo(out)) {
                    part.copyTo(out, true)
                    part.delete()
                }
                onProgress(100)
                out
            } finally {
                if (part.exists()) part.delete()
            }
        }

    /**
     * Checks a downloaded update before it is offered to the installer: it must be signed with the
     * release key, be this app, and be a newer version. Returns "" when it is safe, or the reason.
     */
    fun verifyDownload(ctx: Context, info: UpdateInfo, file: File): String {
        if (!file.exists() || file.length() < 1_000_000L) return "The downloaded file is too small."
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val archive = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return "The downloaded file is not a valid app."
        if (archive.packageName != ctx.packageName) return "The downloaded file is a different app."
        val signers = archive.signingInfo?.apkContentsSigners
        if (signers == null || signers.isEmpty()) return "The downloaded file has no signature."
        var signedByUs = false
        for (s in signers) {
            val hex = MessageDigest.getInstance("SHA-256")
                .digest(s.toByteArray())
                .joinToString("") { String.format(Locale.US, "%02x", it) }
            if (hex == RELEASE_CERT_SHA256) signedByUs = true
        }
        if (!signedByUs) return "The downloaded file is not signed with the release key. Update stopped."
        val newCode = archive.longVersionCode
        val curCode = try {
            pm.getPackageInfo(ctx.packageName, 0).longVersionCode
        } catch (e: Exception) {
            return "Could not read the installed version."
        }
        if (newCode <= curCode) return "The downloaded file is not newer than the installed app."
        if (archive.versionName != info.version) return "The downloaded version does not match."
        return ""
    }

    /** Opens the phone's install screen for the downloaded APK. */
    fun install(ctx: Context, file: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(uri, "application/vnd.android.package-archive")
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(i)
    }

    /** Opens the release page in the browser. */
    fun openPage(ctx: Context, info: UpdateInfo) {
        if (!allowedUrl(info.pageUrl)) return
        try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(info.pageUrl))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) {
            AppLog.d(ctx, "Update page failed: " + e.message)
        }
    }
}

/**
 * The "new version available" popup. It shows the new version and its notes. "Update now" gets the
 * APK and opens the phone's install screen; "Cancel" closes the popup. The popup shows again the
 * next time the app is opened while the new version is still there.
 */
@Composable
fun UpdateDialog(info: UpdateInfo, current: String, onLater: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Null while idle; 0..100 while the APK downloads.
    var progress by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf("") }
    val busy = progress != null

    AlertDialog(
        onDismissRequest = { if (!busy) onLater() },
        title = { Text("New version available") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Call Recorder " + info.version + " is available. You have " + current + "."
                )
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        info.notes.take(900),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())
                    )
                }
                if (busy) {
                    Spacer(Modifier.height(10.dp))
                    Text("Downloading... " + (progress ?: 0) + "%")
                }
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (info.apkUrl.isBlank()) {
                        Updates.openPage(ctx, info)
                        onLater()
                        return@TextButton
                    }
                    error = ""
                    progress = 0
                    scope.launch {
                        try {
                            val f = Updates.download(ctx, info) { p -> progress = p }
                            val problem = Updates.verifyDownload(ctx, info, f)
                            if (problem.isNotEmpty()) {
                                try { f.delete() } catch (e: Exception) { }
                                error = problem
                                progress = null
                            } else {
                                Updates.install(ctx, f)
                                onLater()
                            }
                        } catch (e: Exception) {
                            AppLog.d(ctx, "Update download failed: " + e.message)
                            error = "Download failed. Check the internet and try again."
                            progress = null
                        }
                    }
                }
            ) { Text(if (busy) "Downloading..." else "Update now") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onLater) { Text("Cancel") }
        }
    )
}

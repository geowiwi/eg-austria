package com.energiegemeinschaft.viewer.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import com.energiegemeinschaft.viewer.BuildConfig
import com.energiegemeinschaft.viewer.data.PortalApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A release on GitHub with its APK. */
data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long, val pageUrl: String) {
    fun toJson(): String = JSONObject().put("version", version).put("notes", notes).put("apkUrl", apkUrl)
        .put("size", size).put("pageUrl", pageUrl).toString()

    companion object {
        fun fromJson(s: String?): Release? = s?.let {
            runCatching {
                val o = JSONObject(it)
                Release(o.getString("version"), o.optString("notes"), o.getString("apkUrl"), o.optLong("size"), o.optString("pageUrl"))
            }.getOrNull()
        }
    }
}

/**
 * Update check against the GitHub releases of this project. Android does not allow a sideloaded
 * app to update itself silently, so the APK is downloaded, checked (same package, newer version,
 * same signing key) and handed to the system installer, where the user confirms.
 */
object Updater {
    const val REPO = "geowiwi/eg-austria"
    private const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val MAX_BYTES = 100L * 1024 * 1024

    /** Newest published release, or null if there is none with an APK. */
    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val conn = (URL(LATEST).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", PortalApi.USER_AGENT)
        }
        try {
            val status = conn.responseCode
            if (status == 404) return@withContext null
            if (status !in 200..299) throw IOException("GitHub antwortet mit $status")
            parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    internal fun parse(json: String): Release? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) } ?: return null
        val url = apk.optString("browser_download_url")
        if (!url.startsWith("https://github.com/$REPO/releases/download/")) return null
        return Release(
            version = o.optString("tag_name").removePrefix("v").ifBlank { return null },
            notes = o.optString("body"),
            apkUrl = url,
            size = apk.optLong("size"),
            pageUrl = o.optString("html_url"),
        )
    }

    /**
     * The short "what's new" list for the update hint: the bullet points of the release notes'
     * section whose heading starts with "Neu" (else of the whole text), without Markdown and
     * without technical lines such as checksums.
     */
    fun shortNotes(body: String, max: Int = 5): List<String> {
        val lines = body.lines().map { it.trim() }
        val start = lines.indexOfFirst { it.startsWith("#") && it.trimStart('#').trim().startsWith("Neu", ignoreCase = true) }
        val section = if (start < 0) lines else lines.drop(start + 1).takeWhile { !it.startsWith("#") }
        return section
            .filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
            .map { plain(it.drop(2)) }
            .filter { it.isNotBlank() && !it.contains("SHA-256", ignoreCase = true) }
            .take(max)
    }

    private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")

    private fun plain(s: String): String =
        LINK.replace(s) { it.groupValues[1] }.replace("**", "").replace("__", "").replace("`", "").trim()

    /** "1.0.10" > "1.0.9"; text after "-" (e.g. "-debug") is ignored. */
    fun isNewer(remote: String, local: String = BuildConfig.VERSION_NAME): Boolean {
        fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val r = parts(remote); val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Downloads the APK into the app cache; [progress] gets 0..1 (or -1 if the size is unknown). */
    suspend fun download(context: Context, release: Release, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val part = File(dir, "eg-austria-${release.version}.part")
        val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", PortalApi.USER_AGENT)
        }
        try {
            if (conn.responseCode !in 200..299) throw IOException("Download fehlgeschlagen (${conn.responseCode})")
            if (conn.url.protocol != "https") throw IOException("Unsichere Weiterleitung")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.size
            var done = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > MAX_BYTES) throw IOException("Datei zu groß")
                        out.write(buf, 0, n)
                        progress(if (total > 0) (done.toFloat() / total).coerceAtMost(1f) else -1f)
                    }
                }
            }
            if (release.size > 0 && done != release.size) throw IOException("Download unvollständig")
            File(dir, "eg-austria-${release.version}.apk").also { part.renameTo(it) }
        } catch (e: Exception) {
            part.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    /** Null if [apk] may be installed over this app, otherwise the reason why not. */
    fun verify(context: Context, apk: File): String? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: return "Die heruntergeladene Datei ist keine gültige App."
        val own = pm.getPackageInfo(context.packageName, flags)
        if (archive.packageName != own.packageName) return "Die Datei gehört zu einer anderen App (${archive.packageName})."
        if (versionCode(archive) <= versionCode(own)) return "Die Datei ist nicht neuer als die installierte Version."
        val theirs = signers(archive)
        // If Android cannot read the signature here, its installer still refuses a foreign key.
        if (theirs.isNotEmpty() && theirs != signers(own)) {
            return "Die Datei ist mit einem anderen Schlüssel signiert. " +
                if (BuildConfig.DEBUG) "Debug-Builds lassen sich nicht mit Releases aktualisieren." else "Bitte nicht installieren."
        }
        return null
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun versionCode(p: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()

    private fun signers(p: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val info = p.signingInfo ?: return emptySet()
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION") p.signatures
        } ?: return emptySet()
        return sigs.map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }
}

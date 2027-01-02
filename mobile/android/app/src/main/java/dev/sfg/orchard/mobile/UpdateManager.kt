package dev.sfg.orchard.mobile

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dev.sfg.orchard.connect.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import android.util.Base64
import java.io.File
import java.io.SequenceInputStream
import java.util.Collections
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

data class MobileUpdateMetadata(
    val version: String,
    val codename: String = "",
    val versionCode: Int = 0,
    val apkUrl: String = "",
    val sha256: String = "",
    val publishedAt: String = "",
    val releaseNotes: String = "",
    val parts: List<String> = emptyList(),
    val size: Long = 0L,
)

/** What the update flow is currently doing, for the in-app prompt to render. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val metadata: MobileUpdateMetadata) : UpdateState
    data class Downloading(val version: String, val percent: Int = 0) : UpdateState
    data class Failed(val version: String, val reason: String) : UpdateState
    data class ReadyToInstall(val version: String) : UpdateState
}

class UpdateManager(
    private val context: Context,
    private val isBetaEnabled: () -> Boolean = { false },
) {

    private val baseUrl = "https://guillermo2gamer.github.io/SONIQRA_IA-G2G/descarga"
    private val jsonUrl = "https://raw.githubusercontent.com/Guillermo2Gamer/SONIQRA_IA-G2G/main/descarga/soniqra-version.json"
    private val githubReleasesUrl = jsonUrl

    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()

    fun checkForUpdates() {
        // Debug and canary builds carry their own versionNameSuffix and applicationId; the
        // published release APK is neither an upgrade nor installable over them.
        if (!BuildConfig.UPDATER_ENABLED) return

        thread {
            try {
                val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                val currentCode = packageInfo.longVersionCode.toInt()

                val metadata: MobileUpdateMetadata? = fetchStableUpdateMetadata()

                if (metadata != null && metadata.versionCode > currentCode) {
                    // Surface it and let the user decide; downloading and firing the system
                    // installer unprompted is what made this feel like a random intrusion.
                    mutableState.value = UpdateState.Available(metadata)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed: ${e.message}")
            }
        }
    }

    private fun fetchStableUpdateMetadata(): MobileUpdateMetadata? = runCatching {
        val connection = URL(jsonUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.useCaches = false
        connection.setRequestProperty("Cache-Control", "no-cache")

        if (connection.responseCode == HttpURLConnection.HTTP_OK) {
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            parseSoniqraManifest(response)
        } else {
            null
        }
    }.getOrNull()

    private fun fetchBetaUpdateMetadata(): MobileUpdateMetadata? = runCatching {
        val connection = URL(githubReleasesUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "Orchard-Android")
        connection.connectTimeout = 5000
        connection.readTimeout = 5000

        if (connection.responseCode == HttpURLConnection.HTTP_OK) {
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val meta = parseGitHubReleasesMetadata(response)
            if (meta != null) return@runCatching meta
        }

        // If GitHub releases did not return beta metadata, check if there's a newer stable release.
        fetchStableUpdateMetadata()
    }.getOrNull()

    fun dismiss() {
        mutableState.value = UpdateState.Idle
    }

    companion object {
        private const val TAG = "UpdateManager"

        fun parseUpdateMetadata(jsonString: String): MobileUpdateMetadata {
            val json = JSONObject(jsonString)
            return MobileUpdateMetadata(
                version = json.getString("version"),
                codename = json.optString("codename", ""),
                versionCode = json.optInt("versionCode", 0),
                apkUrl = json.optString("apkUrl", ""),
                sha256 = json.optString("sha256", ""),
                publishedAt = json.optString("publishedAt", ""),
                releaseNotes = json.optString("releaseNotes", ""),
            )
        }

        /** SONIQRA download manifest: {versionCode, sha256, parts[]}. */
        fun parseSoniqraManifest(jsonString: String): MobileUpdateMetadata {
            val json = JSONObject(jsonString)
            val code = json.optInt("versionCode", 0)
            val partsArray = json.optJSONArray("parts")
            val parts = if (partsArray == null) emptyList() else List(partsArray.length()) { partsArray.optString(it) }.filter { it.isNotBlank() }
            return MobileUpdateMetadata(
                version = if (code > 0) code.toString() else json.optString("version", ""),
                versionCode = code,
                apkUrl = "https://guillermo2gamer.github.io/SONIQRA_IA-G2G/descarga/descargar.html?v=$code",
                sha256 = json.optString("sha256", ""),
                releaseNotes = json.optString("releaseNotes", "Nueva versión de SONIQRA IA lista para descargar e instalar encima, sin perder tus datos."),
                parts = parts,
                size = json.optLong("size", 0L),
            )
        }

        fun parseGitHubReleasesMetadata(
            releasesJson: String,
            fetchManifest: (String) -> String? = { url ->
                runCatching {
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.connectTimeout = 5000
                    conn.readTimeout = 5000
                    if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                        conn.inputStream.bufferedReader().use { it.readText() }
                    } else null
                }.getOrNull()
            },
        ): MobileUpdateMetadata? {
            val array = JSONArray(releasesJson)
            for (i in 0 until array.length()) {
                val releaseObj = array.getJSONObject(i)
                val tagName = releaseObj.optString("tag_name", "").removePrefix("v").removePrefix("V").trim()
                if (tagName.isEmpty()) continue

                val assets = releaseObj.optJSONArray("assets") ?: JSONArray()
                var manifestUrl: String? = null
                var apkUrl: String? = null

                for (j in 0 until assets.length()) {
                    val asset = assets.getJSONObject(j)
                    val name = asset.optString("name", "")
                    val downloadUrl = asset.optString("browser_download_url", "")
                    if (name.equals("latest-android.json", ignoreCase = true)) {
                        manifestUrl = downloadUrl
                    } else if (name.endsWith(".apk", ignoreCase = true) && apkUrl == null) {
                        apkUrl = downloadUrl
                    }
                }

                if (manifestUrl != null) {
                    val manifestContent = fetchManifest(manifestUrl)
                    if (manifestContent != null) {
                        return parseUpdateMetadata(manifestContent)
                    }
                }

                if (apkUrl != null) {
                    val body = releaseObj.optString("body", "")
                    val publishedAt = releaseObj.optString("published_at", "")
                    return MobileUpdateMetadata(
                        version = tagName,
                        apkUrl = apkUrl,
                        releaseNotes = body,
                        publishedAt = publishedAt,
                    )
                }
            }
            return null
        }

        fun compareVersions(latest: String, current: String?): Int {
            if (current == null) return 1

            fun parseSemver(value: String): Pair<List<Int>, String?> {
                val clean = value.trim().removePrefix("v").removePrefix("V")
                val dashIndex = clean.indexOf('-')
                val (base, pre) = if (dashIndex >= 0) {
                    clean.substring(0, dashIndex) to clean.substring(dashIndex + 1)
                } else {
                    clean to null
                }
                val numbers = base.split(".").map { segment ->
                    segment.takeWhile(Char::isDigit).toIntOrNull() ?: 0
                }
                return numbers to pre
            }

            val (lParts, lPre) = parseSemver(latest)
            val (cParts, cPre) = parseSemver(current)

            val length = maxOf(lParts.size, cParts.size)
            for (i in 0 until length) {
                val l = lParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (l > c) return 1
                if (l < c) return -1
            }

            if (lPre == null && cPre == null) return 0
            if (lPre == null && cPre in listOf("debug", "canary", "rc1")) return 0
            if (cPre == null && lPre in listOf("debug", "canary", "rc1")) return 0

            if (lPre == null && cPre != null) return 1
            if (lPre != null && cPre == null) return -1

            if (lPre != null && cPre != null) {
                if (lPre == cPre) return 0
                fun preParts(s: String) = s.split(".").map { seg ->
                    seg.toIntOrNull()?.let { Pair(true, it) } ?: Pair(false, seg)
                }
                val lp = preParts(lPre)
                val cp = preParts(cPre)
                val pLen = maxOf(lp.size, cp.size)
                for (i in 0 until pLen) {
                    val lSeg = lp.getOrNull(i)
                    val cSeg = cp.getOrNull(i)
                    if (lSeg == null) return -1
                    if (cSeg == null) return 1
                    if (lSeg.first && cSeg.first) {
                        val lNum = lSeg.second as Int
                        val cNum = cSeg.second as Int
                        if (lNum != cNum) return lNum.compareTo(cNum)
                    } else {
                        val lStr = lSeg.second.toString()
                        val cStr = cSeg.second.toString()
                        if (lStr != cStr) return lStr.compareTo(cStr)
                    }
                }
            }

            return 0
        }
    }

    fun downloadAndInstallUpdate(metadata: MobileUpdateMetadata) {
        // SONIQRA 20058: integrated update, inside SONIQRA itself — no separate
        // Descargas app, no browser page. Downloads the split base64 parts,
        // resumes finished parts, decodes them as ONE continuous stream
        // (each part is a cut of the whole base64, length not multiple of 4),
        // verifies size + SHA-256 and opens the installer over the top.
        mutableState.value = UpdateState.Downloading(metadata.version, 0)
        thread {
            try {
                val meta = if (metadata.parts.isNotEmpty()) metadata
                    else fetchStableUpdateMetadata()?.takeIf { it.versionCode == metadata.versionCode } ?: metadata
                require(meta.parts.isNotEmpty()) { "Manifiesto sin partes" }
                val dir = File(context.cacheDir, "soniqra-update/${meta.sha256.take(16)}").apply { mkdirs() }
                // Drop stale versions' parts.
                dir.parentFile?.listFiles()?.filter { it != dir }?.forEach { it.deleteRecursively() }
                meta.parts.forEachIndexed { index, name ->
                    val done = File(dir, name)
                    if (!done.exists() || done.length() == 0L) {
                        val tmp = File(dir, "$name.part")
                        var lastError: Exception? = null
                        for (attempt in 1..4) {
                            try {
                                val conn = URL("$baseUrl/$name").openConnection() as HttpURLConnection
                                conn.connectTimeout = 15000; conn.readTimeout = 60000
                                conn.useCaches = false
                                conn.setRequestProperty("Cache-Control", "no-cache")
                                val existing = if (tmp.exists()) tmp.length() else 0L
                                if (existing > 0) conn.setRequestProperty("Range", "bytes=$existing-")
                                val code = conn.responseCode
                                check(code == HttpURLConnection.HTTP_OK || code == HttpURLConnection.HTTP_PARTIAL) { "HTTP $code" }
                                val append = code == HttpURLConnection.HTTP_PARTIAL && existing > 0
                                conn.inputStream.use { input ->
                                    java.io.FileOutputStream(tmp, append).use { out -> input.copyTo(out, 64 * 1024) }
                                }
                                lastError = null; break
                            } catch (e: Exception) { lastError = e; Thread.sleep(800L * attempt) }
                        }
                        if (lastError != null) throw lastError
                        check(tmp.renameTo(done)) { "No se pudo guardar la parte ${index + 1}" }
                    }
                    mutableState.value = UpdateState.Downloading(
                        meta.version, ((index + 1) * 100 / meta.parts.size).coerceIn(0, 99),
                    )
                }
                val apk = File(dir, "SONIQRA-IA-${meta.version}.apk")
                val streams = Collections.enumeration(meta.parts.map { File(dir, it).inputStream() })
                android.util.Base64InputStream(SequenceInputStream(streams), Base64.DEFAULT).use { input ->
                    apk.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                }
                if (meta.size > 0) check(apk.length() == meta.size) { "Tamaño no coincide" }
                if (meta.sha256.isNotBlank()) {
                    check(sha256Of(apk).equals(meta.sha256, ignoreCase = true)) {
                        dir.deleteRecursively(); "Huella no coincide; vuelve a tocar descargar"
                    }
                }
                mutableState.value = UpdateState.ReadyToInstall(meta.version)
                installApk(apk)
            } catch (e: Exception) {
                Log.w(TAG, "Integrated update failed: ${e.message}")
                mutableState.value = UpdateState.Failed(
                    metadata.version,
                    "No se pudo descargar dentro de SONIQRA (${e.message ?: "error"}). Toca de nuevo: reanuda donde iba.",
                )
            }
        }
    }

    private fun Cursor.statusOf(): Int =
        getInt(getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))

    private fun sha256Of(file: File): String = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    private fun installApk(apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

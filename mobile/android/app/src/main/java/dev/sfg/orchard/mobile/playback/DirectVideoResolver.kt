/*
 * Copyright (C) 2026 SFG545
 *
 * This file is part of Orchard.
 *
 * Orchard is free software: you can redistribute it and/or modify it under the
 * terms of the GNU Affero General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option) any
 * later version.
 *
 * Orchard is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
 * A PARTICULAR PURPOSE. See the GNU Affero General Public License for more
 * details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with Orchard. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.sfg.orchard.mobile.playback

import android.util.Log
import dev.sfg.orchard.mobile.auth.YouTubeSession
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Direct picture+sound streams for normal YouTube videos and Shorts, from
 * InnerTube player clients that hand out plain URLs: no signature cipher, no
 * n-sig, no PO token in the URL. Verified live against public videos: IOS,
 * ANDROID and ANDROID_VR (the last one needs visitorData or it answers
 * LOGIN_REQUIRED "confirm you are not a bot") return avc1 + mp4a adaptive
 * formats whose URLs answer bounded Range requests with 206. The WEB and
 * WEB_EMBEDDED_PLAYER clients answer UNPLAYABLE/ERROR for the same videos,
 * which is the embed error 152 family, and the WEB_REMIX music resolver
 * gives no usable stream for normal uploads. Calls block; call on IO.
 */
class DirectVideoResolver(
    private val http: OkHttpClient,
    private val session: () -> YouTubeSession?,
) {
    private val candidatesCache = ConcurrentHashMap<String, List<VideoStreams>>()

    // Short timeouts: a dead route must fail in seconds, not stack up
    // behind the shared client's 12 s connect / 25 s read.
    private val fastHttp: OkHttpClient = http.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    private val pool = Executors.newFixedThreadPool(8) { runnable ->
        Thread(runnable, "soniqra-video-resolver").apply { isDaemon = true }
    }

    /** Warm the cache for the next Short so swiping feels instant. */
    fun prefetch(videoId: String) {
        if (candidatesCache.containsKey(videoId)) return
        pool.execute { runCatching { candidates(videoId) } }
    }

    @Volatile private var visitorData: String = ""

    fun resolve(videoId: String, maxHeight: Int): VideoStreams? =
        candidates(videoId).firstOrNull { maxHeight <= 0 || it.height <= maxHeight }
            ?: candidates(videoId).firstOrNull()

    /**
     * Every playable source for one video, best first, so the player can
     * walk the list on error instead of dying on the first source: the
     * progressive muxed file first (one file, nothing to merge, the most
     * robust on a phone network), then adaptive picture+sound per client
     * and height. Anonymous clients go first (the verified URLs); the
     * signed-in pass covers age-restricted or members-only videos. Every
     * candidate is probed with a bounded range before it is handed over.
     */
    /** Drops cached URLs: a 403-condemned URL must never be handed back. */
    fun invalidate(videoId: String) {
        candidatesCache.remove(videoId)
    }

    fun candidates(videoId: String, forceFresh: Boolean = false): List<VideoStreams> {
        if (forceFresh) candidatesCache.remove(videoId)
        candidatesCache[videoId]
            ?.takeIf {
                it.isNotEmpty() &&
                    it.first().picture.expiresAtMs > System.currentTimeMillis() + EXPIRY_MARGIN_MS
            }
            ?.let { return it }
        // Race the anonymous clients in parallel and keep the first
        // client that answers with playable streams; probing every
        // client in series took minutes on mobile data. The signed-in
        // pass only runs when anonymous gives nothing (age-restricted
        // or members-only videos).
        var found = raceClients(videoId, signedIn = false)
        if (found.isEmpty() && !session()?.cookie.isNullOrBlank()) {
            found = raceClients(videoId, signedIn = true)
        }
        // Verified live (2026-12-29, long video vs Short): without a PO
        // token googlevideo only serves the first ~1 MB of every audio
        // format and of picture formats under 720p, then answers 403;
        // 720p-and-up picture keeps serving sequential ranges, and a
        // Short's whole files fit under the cap, which is why Shorts
        // played and long videos died buffering at 00:00. So usable
        // (uncapped) sources first, 720p before 1080p (mobile data),
        // capped-sound sources last: their picture is still good and
        // the caller can pair it with PO-token audio.
        val ordered = found.sortedWith(
            compareBy<VideoStreams> { it.soundCapped }
                .thenByDescending { it.picture.url == it.sound.url }
                .thenBy {
                    when (it.height) {
                        720 -> 0
                        1080 -> 1
                        480 -> 2
                        360 -> 3
                        240 -> 4
                        144 -> 5
                        else -> 6
                    }
                },
        )
        if (ordered.isNotEmpty()) candidatesCache[videoId] = ordered
        return ordered
    }

    /**
     * Every client's sources merged, for downloads: the playback race
     * keeps only the first client that answers, but that client's URL
     * can be refused mid-file (403 at several MB in 20041) while
     * another client's serves the whole file. Downloads walk them all.
     */
    fun downloadCandidates(videoId: String): List<VideoStreams> {
        val futures = CLIENTS.map { client ->
            pool.submit(Callable {
                runCatching { resolveAllWith(client, videoId, signedIn = false) }
                    .getOrDefault(emptyList())
            })
        }
        var all = futures.flatMap { future ->
            runCatching { future.get(RACE_DEADLINE_MS, TimeUnit.MILLISECONDS) }
                .getOrDefault(emptyList())
        }
        if (all.isEmpty() && !session()?.cookie.isNullOrBlank()) {
            all = CLIENTS.flatMap { client ->
                runCatching { resolveAllWith(client, videoId, signedIn = true) }
                    .getOrDefault(emptyList())
            }
        }
        return all.distinctBy { it.picture.url }
            .sortedWith(
                compareBy<VideoStreams> { it.soundCapped }
                    .thenByDescending { it.picture.url == it.sound.url }
                    .thenBy {
                        when (it.height) {
                            720 -> 0
                            1080 -> 1
                            480 -> 2
                            360 -> 3
                            240 -> 4
                            144 -> 5
                            else -> 6
                        }
                    },
            )
    }

    private fun raceClients(videoId: String, signedIn: Boolean): List<VideoStreams> {
        val futures = CLIENTS.map { client ->
            pool.submit(Callable {
                runCatching { resolveAllWith(client, videoId, signedIn) }
                    .onFailure { Log.w(TAG, "${client.name} failed for $videoId", it) }
                    .getOrDefault(emptyList())
            })
        }
        // First non-empty answer wins; stragglers are cancelled so a
        // slow client never holds playback hostage.
        val deadline = System.currentTimeMillis() + RACE_DEADLINE_MS
        while (System.currentTimeMillis() < deadline) {
            for (future in futures) {
                if (future.isDone) {
                    val result = runCatching { future.get() }.getOrDefault(emptyList())
                    if (result.isNotEmpty()) {
                        futures.forEach { it.cancel(true) }
                        return result
                    }
                }
            }
            if (futures.all { it.isDone }) break
            Thread.sleep(40)
        }
        futures.forEach { it.cancel(true) }
        return futures.firstNotNullOfOrNull { future ->
            if (future.isDone && !future.isCancelled) {
                runCatching { future.get() }.getOrDefault(emptyList())
                    .takeIf { it.isNotEmpty() }
            } else {
                null
            }
        } ?: emptyList()
    }

    private fun resolveAllWith(
        client: Client,
        videoId: String,
        signedIn: Boolean,
    ): List<VideoStreams> {
        val json = player(client, videoId, signedIn) ?: return emptyList()
        json.optJSONObject("responseContext")?.optString("visitorData")
            ?.takeIf(String::isNotBlank)?.let { visitorData = it }
        val status = json.optJSONObject("playabilityStatus")
        if (status?.optString("status") != "OK") {
            Log.w(
                TAG,
                "${client.name} signedIn=$signedIn $videoId: " +
                    "${status?.optString("status")} ${status?.optString("reason")}",
            )
            return emptyList()
        }
        val streaming = json.optJSONObject("streamingData") ?: return emptyList()
        val expiresAtMs = System.currentTimeMillis() +
            streaming.optLong("expiresInSeconds", DEFAULT_LIFETIME_SECONDS) * 1000
        val adaptive = formats(streaming.optJSONArray("adaptiveFormats"))
        val heights = adaptive.filter { it.isVideo && it.isAvc1 }
            .map { it.quality }.distinct().sorted()
        val sound = pickAudio(adaptive)
        val options = mutableListOf<VideoStreams>()
        // Progressive muxed file (itag 18 family): one file, both roles.
        pickVideo(formats(streaming.optJSONArray("formats")), 0)?.let { muxed ->
            val stream = muxed.toStream(client, expiresAtMs)
            options += VideoStreams(stream, stream, muxed.quality, heights,
                        source = "${client.name} ${muxed.quality}p muxed")
        }
        if (sound != null) {
            for (height in listOf(720, 1080, 480, 360, 240, 144)) {
                val picture = pickVideo(adaptive, height) ?: continue
                if (options.any { it.picture.url == picture.url }) continue
                options += VideoStreams(
                    picture = picture.toStream(client, expiresAtMs),
                    sound = sound.toStream(client, expiresAtMs),
                    height = picture.quality,
                    heights = heights,
                    source = "${client.name} ${picture.quality}p",
                )
            }
        }
        // A URL the CDN refuses is worse than no URL: probe both files
        // with a small bounded range. The head alone lies for long
        // videos (first ~1 MB serves, the rest 403s without a PO
        // token), so a file bigger than the cap is also probed past
        // it; capped sound is flagged, not dropped, because its
        // picture can pair with PO-token audio from the provider.
        val probeFutures = options.map { option ->
            pool.submit(Callable {
                if (!probe(option.picture, 0) || !probe(option.sound, 0)) {
                    return@Callable null
                }
                val pictureCapped = option.picture.contentLength > CAP_BYTES &&
                    !probe(option.picture, CAP_BYTES)
                if (pictureCapped) return@Callable null
                val soundCapped = option.sound.contentLength > CAP_BYTES &&
                    !probe(option.sound, CAP_BYTES)
                option.copy(soundCapped = soundCapped)
            })
        }
        val playable = probeFutures.mapNotNull { future ->
            runCatching { future.get(PROBE_DEADLINE_MS, TimeUnit.MILLISECONDS) }
                .getOrNull()
        }
        if (playable.isEmpty() && options.isNotEmpty()) {
            Log.w(TAG, "${client.name} signedIn=$signedIn $videoId: stream probe refused")
        }
        playable.forEach {
            Log.i(
                TAG,
                "${client.name} signedIn=$signedIn $videoId: ${it.height}p direct" +
                    if (it.soundCapped) " (sound capped)" else "",
            )
        }
        return playable
    }

    private fun player(client: Client, videoId: String, signedIn: Boolean): JSONObject? {
        val clientJson = JSONObject(client.context.toString())
        val visitor = visitorData.ifBlank { session()?.visitorData.orEmpty() }
        if (visitor.isNotBlank()) clientJson.put("visitorData", visitor)
        val body = JSONObject()
            .put("context", JSONObject().put("client", clientJson))
            .put("videoId", videoId)
            .put("playbackContext", JSONObject().put(
                "contentPlaybackContext",
                JSONObject().put("html5Preference", "HTML5_PREF_WANTS"),
            ))
            .put("racyCheckOk", true)
            .put("contentCheckOk", true)
        val builder = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?key=$WEB_KEY&prettyPrint=false")
            .header("Content-Type", "application/json")
            .header("User-Agent", client.userAgent)
            .header("X-YouTube-Client-Name", client.clientId)
            .header("X-YouTube-Client-Version", client.context.optString("clientVersion"))
            .header("Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("Accept-Language", "es-419,es;q=0.9")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
        if (visitor.isNotBlank()) builder.header("X-Goog-Visitor-Id", visitor)
        if (signedIn) {
            session()?.let { s ->
                if (s.cookie.isNotBlank()) {
                    builder.header("Cookie", s.cookie)
                    sapisid(s.cookie)?.let { id ->
                        val ts = System.currentTimeMillis() / 1000
                        builder.header("Authorization", "SAPISIDHASH ${ts}_${sha1("$ts $id $ORIGIN")}")
                    }
                    builder.header("X-Goog-AuthUser", s.accountIndex.toString())
                }
            }
        }
        return fastHttp.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "${client.name} player HTTP ${response.code} for $videoId")
                return@use null
            }
            response.body?.string()?.let { JSONObject(it) }
        }
    }

    private fun probe(stream: ResolvedStream, offset: Long): Boolean = runCatching {
        val request = Request.Builder()
            .url(stream.url)
            .header("User-Agent", stream.userAgent)
            .header("Range", "bytes=$offset-${offset + 1023}")
            .build()
        fastHttp.newCall(request).execute().use { it.code == 200 || it.code == 206 }
    }.getOrDefault(false)

    private data class Format(
        val url: String,
        val mimeType: String,
        val width: Int,
        val height: Int,
        val bitrate: Int,
        val contentLength: Long,
        val audioLanguage: String = "",
        val audioIsDefault: Boolean = false,
    ) {
        val isVideo get() = mimeType.startsWith("video/")
        val isAvc1 get() = "avc1" in mimeType
        /** Short side, so a 720x1280 Short counts as 720 like a 1280x720 video. */
        val quality get() = minOf(width, height).takeIf { it > 0 } ?: height
    }

    private fun formats(array: JSONArray?): List<Format> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val f = array.optJSONObject(i) ?: return@mapNotNull null
            // Only plain URLs: ciphered formats need signature/n-sig solving
            // these clients do not ask for.
            val url = f.optString("url").takeIf(String::isNotBlank) ?: return@mapNotNull null
            Format(
                url = url,
                mimeType = f.optString("mimeType"),
                width = f.optInt("width"),
                height = f.optInt("height"),
                bitrate = f.optInt("bitrate"),
                contentLength = f.optString("contentLength").toLongOrNull() ?: 0,
                audioLanguage = f.optJSONObject("audioTrack")?.let { track ->
                    track.optString("id").substringBefore('.')
                        .ifBlank { track.optString("displayName") }
                }.orEmpty().lowercase(),
                audioIsDefault = f.optJSONObject("audioTrack")
                    ?.optBoolean("audioIsDefault") ?: false,
            )
        }
    }

    private fun pickVideo(formats: List<Format>, maxHeight: Int): Format? {
        val videos = formats.filter { it.isVideo && it.quality > 0 }
        if (videos.isEmpty()) return null
        // avc1 decodes everywhere; vp9 next, av01 last.
        for (pool in listOf(
            videos.filter { it.isAvc1 },
            videos.filter { "vp9" in it.mimeType || "vp09" in it.mimeType },
            videos,
        )) {
            if (pool.isEmpty()) continue
            val within = pool.filter { maxHeight <= 0 || it.quality <= maxHeight }
            return if (within.isNotEmpty()) {
                within.maxWith(compareBy({ it.quality }, { it.bitrate }))
            } else {
                pool.minWith(compareBy({ it.quality }, { it.bitrate }))
            }
        }
        return null
    }

    private fun pickAudio(formats: List<Format>): Format? {
        val audios = formats.filter { it.mimeType.startsWith("audio/") }
        if (audios.isEmpty()) return null
        val mp4a = audios.filter { "mp4a" in it.mimeType }
        val pool = mp4a.ifEmpty { audios }
        // Spanish soundtrack first when the video carries one (the
        // player context already asks hl=es-419, so the default track
        // is usually Spanish; this covers multi-audio uploads).
        val spanish = pool.filter {
            it.audioLanguage.startsWith("es") || "espa" in it.audioLanguage
        }
        val chosen = spanish.ifEmpty { pool.filter { it.audioIsDefault } }
            .ifEmpty { pool }
        return chosen.maxByOrNull { it.bitrate }
    }

    private fun Format.toStream(client: Client, expiresAtMs: Long) = ResolvedStream(
        url = url,
        mimeType = mimeType.ifBlank { "video/mp4" },
        expiresAtMs = expiresAtMs,
        bitrateKbps = bitrate / 1000,
        userAgent = client.userAgent,
        contentLength = contentLength,
        origin = ORIGIN,
        referer = "$ORIGIN/",
    )

    private fun sapisid(cookie: String): String? {
        val map = cookie.split(';').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i).trim() to part.substring(i + 1).trim()
        }.toMap()
        return map["SAPISID"] ?: map["__Secure-3PAPISID"] ?: map["__Secure-1PAPISID"]
    }

    private fun sha1(value: String): String =
        MessageDigest.getInstance("SHA-1").digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private class Client(
        val name: String,
        val clientId: String,
        val userAgent: String,
        val context: JSONObject,
    )

    private companion object {
        const val TAG = "DirectVideoResolver"
        const val ORIGIN = "https://www.youtube.com"
        // Public InnerTube WEB client key, the same one youtube.com ships.
        const val WEB_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        const val DEFAULT_LIFETIME_SECONDS = 6 * 60 * 60L
        const val EXPIRY_MARGIN_MS = 2 * 60 * 1000L
        const val RACE_DEADLINE_MS = 9_000L
        const val PROBE_DEADLINE_MS = 6_000L
        /** Past this offset, PO-token-less audio/low picture answers 403. */
        const val CAP_BYTES = 1024L * 1024

        fun client(
            name: String,
            clientId: String,
            userAgent: String,
            context: JSONObject,
        ) = Client(name, clientId, userAgent, context)

        val CLIENTS = listOf(
            client(
                "IOS", "5",
                "com.google.ios.youtube/20.11.6 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                JSONObject()
                    .put("clientName", "IOS")
                    .put("clientVersion", "20.11.6")
                    .put("deviceMake", "Apple")
                    .put("deviceModel", "iPhone16,2")
                    .put("osName", "iOS")
                    .put("osVersion", "18.3.2.22D82")
                    .put("hl", "es-419")
                    .put("gl", "MX"),
            ),
            client(
                "ANDROID", "3",
                "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
                JSONObject()
                    .put("clientName", "ANDROID")
                    .put("clientVersion", "20.10.38")
                    .put("osName", "Android")
                    .put("osVersion", "14")
                    .put("androidSdkVersion", 34)
                    .put("hl", "es-419")
                    .put("gl", "MX"),
            ),
            client(
                "ANDROID_VR", "28",
                "com.google.android.apps.youtube.vr.oculus/1.65.10 " +
                    "(Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                JSONObject()
                    .put("clientName", "ANDROID_VR")
                    .put("clientVersion", "1.65.10")
                    .put("deviceMake", "Oculus")
                    .put("deviceModel", "Quest 3")
                    .put("osName", "Android")
                    .put("osVersion", "12L")
                    .put("androidSdkVersion", 32)
                    .put("hl", "es-419")
                    .put("gl", "MX"),
            ),
        )
    }
}

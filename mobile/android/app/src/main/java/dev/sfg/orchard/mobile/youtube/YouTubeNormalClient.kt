package dev.sfg.orchard.mobile.youtube

import dev.sfg.orchard.mobile.auth.YouTubeSession
import dev.sfg.orchard.mobile.model.Artist
import dev.sfg.orchard.mobile.model.CatalogItem
import dev.sfg.orchard.mobile.model.MUSIC_VIDEO_TYPE_UGC
import dev.sfg.orchard.mobile.model.Playlist
import dev.sfg.orchard.mobile.model.Track
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Normal YouTube (not YouTube Music) through the public InnerTube WEB client,
 * the same approach Koda-style players use: home feed, the signed-in account's
 * subscriptions feed and plain video/channel search. Own implementation; no
 * Koda code. Auth reuses the session the app already captured for YouTube
 * Music, signed the standard SAPISIDHASH way.
 */
class YouTubeNormalClient(
    private val http: OkHttpClient,
    private val session: () -> YouTubeSession?,
) {
    /** "Para ti" home feed of normal YouTube. */
    suspend fun home(): List<CatalogItem> = browse("FEwhat_to_watch")

    /** Latest videos from the account's subscriptions; empty when signed out. */
    suspend fun subscriptions(): List<CatalogItem> {
        if (session() == null) return emptyList()
        return browse("FEsubscriptions")
    }

    /** Watch history of the signed-in account; empty when signed out. */
    suspend fun history(): List<CatalogItem> {
        if (session() == null) return emptyList()
        return browse("FEhistory")
    }

    /** "Videos que me gustan" (LL playlist); empty when signed out. */
    suspend fun likedVideos(): List<CatalogItem> {
        if (session() == null) return emptyList()
        return browse("VLLL")
    }

    /** "Ver más tarde" (WL playlist); empty when signed out. */
    suspend fun watchLater(): List<CatalogItem> {
        if (session() == null) return emptyList()
        return browse("VLWL")
    }

    /** The account's own playlists (Mi perfil > Playlists). */
    suspend fun playlists(): List<CatalogItem> {
        if (session() == null) return emptyList()
        val out = mutableListOf<CatalogItem>()
        for (browseId in listOf("FEplaylist_aggregation", "FElibrary")) {
            val body = JSONObject().put("context", context()).put("browseId", browseId)
            val json = post("browse", body) ?: continue
            walk(json) { obj ->
                obj.optJSONObject("playlistRenderer")?.let { r ->
                    val id = r.optString("playlistId")
                    val title = textOf(r, "title")
                    if (id.isNotBlank() && title.isNotBlank()) {
                        out += CatalogItem.Collection(Playlist(
                            id = id, title = title,
                            artworkUrl = bestThumb(r.optJSONObject("thumbnail")?.optJSONArray("thumbnails")),
                            trackCount = r.optString("videoCount").toIntOrNull()
                                ?: textOf(r, "videoCountText").filter(Char::isDigit).toIntOrNull(),
                        ))
                    }
                }
                obj.optJSONObject("lockupViewModel")?.let { l ->
                    if (l.optString("contentType") == "LOCKUP_CONTENT_TYPE_PLAYLIST") {
                        val id = l.optString("contentId")
                        val meta = l.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
                        val title = meta?.optJSONObject("title")?.optString("content").orEmpty()
                        val sources = l.optJSONObject("contentImage")
                            ?.optJSONObject("collectionThumbnailViewModel")
                            ?.optJSONObject("primaryThumbnail")?.optJSONObject("thumbnailViewModel")
                            ?.optJSONObject("image")?.optJSONArray("sources")
                        if (id.isNotBlank() && title.isNotBlank()) {
                            out += CatalogItem.Collection(Playlist(
                                id = id, title = title, artworkUrl = bestThumb(sources),
                            ))
                        }
                    }
                }
            }
            if (out.isNotEmpty()) break
        }
        return out.distinctBy { it.stableId }.take(48)
    }

    /** Videos inside one playlist. */
    suspend fun playlistVideos(playlistId: String): List<CatalogItem> {
        if (session() == null || playlistId.isBlank()) return emptyList()
        return browse(if (playlistId.startsWith("VL")) playlistId else "VL$playlistId")
    }

    /**
     * Shorts feed of normal YouTube, personalized first: the Shorts shelves
     * inside the signed-in account's own home and subscriptions feeds are
     * the recommendations YouTube already picked for this account, in its
     * language. FEshorts is not a valid browse id for the WEB client (the
     * endpoint answers 400, verified live). A Spanish/MX search shelf is
     * only the last fallback, never the first source.
     */
    suspend fun shorts(): List<CatalogItem> {
        val personal = (browseShorts("FEwhat_to_watch") + browseShorts("FEsubscriptions"))
            .distinctBy { it.stableId }
        if (personal.size >= 6) return personal.take(36)
        val searched = searchShorts("shorts en español")
        return (personal + searched).distinctBy { it.stableId }.take(36)
    }

    /** Only the Shorts shelf entries of one browse feed, nothing else. */
    private suspend fun browseShorts(browseId: String): List<CatalogItem> {
        val body = JSONObject()
            .put("context", context())
            .put("browseId", browseId)
        val json = post("browse", body) ?: return emptyList()
        val videos = mutableListOf<CatalogItem>()
        walk(json) { obj ->
            obj.optJSONObject("reelItemRenderer")?.let { parseReel(it)?.let(videos::add) }
            obj.optJSONObject("shortsLockupViewModel")?.let { parseShortsLockup(it)?.let(videos::add) }
        }
        return videos.distinctBy { it.stableId }
    }

    /** Only the Shorts shelf of a search response, never plain videos. */
    private suspend fun searchShorts(query: String): List<CatalogItem> {
        val body = JSONObject()
            .put("context", context())
            .put("query", query)
        val json = post("search", body) ?: return emptyList()
        val videos = mutableListOf<CatalogItem>()
        walk(json) { obj ->
            obj.optJSONObject("reelItemRenderer")?.let { parseReel(it)?.let(videos::add) }
            obj.optJSONObject("shortsLockupViewModel")?.let { parseShortsLockup(it)?.let(videos::add) }
        }
        return videos.distinctBy { it.stableId }.take(36)
    }

    data class AccountInfo(
        val name: String = "",
        val handle: String = "",
        val avatarUrl: String = "",
        val channelId: String = "",
    )

    /**
     * Signed-in account header (name, @handle, avatar, own channel id) from
     * the InnerTube account menu. Null when signed out or it does not answer.
     */
    suspend fun account(): AccountInfo? {
        if (session() == null) return null
        val body = JSONObject().put("context", context())
        val json = post("account/account_menu", body) ?: return null
        var name = ""
        var handle = ""
        var avatar = ""
        var channelId = ""
        walk(json) { obj ->
            obj.optJSONObject("activeAccountHeaderRenderer")?.let { header ->
                if (name.isBlank()) name = textOf(header, "accountName")
                if (handle.isBlank()) handle = textOf(header, "channelHandle")
                if (avatar.isBlank()) {
                    avatar = bestThumb(header.optJSONObject("accountPhoto")?.optJSONArray("thumbnails"))
                }
            }
            // The "Your channel" entry carries a browse endpoint to the
            // account's own channel (UC...).
            obj.optJSONObject("browseEndpoint")?.let { endpoint ->
                val id = endpoint.optString("browseId")
                val canonical = endpoint.optString("canonicalBaseUrl")
                if (channelId.isBlank() && id.startsWith("UC") &&
                    (canonical.contains("/channel/") || canonical.startsWith("/@"))
                ) {
                    channelId = id
                }
            }
        }
        if (name.isBlank() && handle.isBlank() && avatar.isBlank() && channelId.isBlank()) return null
        return AccountInfo(name = name, handle = handle, avatarUrl = avatar, channelId = channelId)
    }

    suspend fun search(query: String): Pair<List<CatalogItem>, List<CatalogItem>> {
        val body = JSONObject()
            .put("context", context())
            .put("query", query)
        val json = post("search", body) ?: return emptyList<CatalogItem>() to emptyList()
        val videos = mutableListOf<CatalogItem>()
        val channels = mutableListOf<CatalogItem>()
        walk(json) { obj ->
            obj.optJSONObject("videoRenderer")?.let { parseVideo(it)?.let(videos::add) }
            obj.optJSONObject("channelRenderer")?.let { parseChannel(it)?.let(channels::add) }
        }
        return channels.distinctBy { it.stableId }.take(10) to
            videos.distinctBy { it.stableId }.take(30)
    }

    /**
     * Videos of one channel, opened by its real channelId (browse), never by
     * searching its name. Asks for the channel's Videos tab first and falls
     * back to the channel page itself if that tab comes back empty.
     */
    suspend fun channelVideos(channelId: String, channelName: String = ""): List<CatalogItem> {
        if (channelId.isBlank()) return emptyList()
        var videos = browse(channelId, CHANNEL_VIDEOS_PARAMS)
        if (videos.isEmpty()) videos = browse(channelId)
        if (channelName.isBlank()) return videos
        // Channel pages omit the owner on each video; fill it back in so
        // cards, the player and downloads still name the channel.
        return videos.map { item ->
            if (item is CatalogItem.Song && item.track.artist.isBlank()) {
                CatalogItem.Song(item.track.copy(artist = channelName))
            } else {
                item
            }
        }
    }

    private suspend fun browse(
        browseId: String,
        params: String? = null,
        includeShorts: Boolean = false,
    ): List<CatalogItem> {
        val body = JSONObject()
            .put("context", context())
            .put("browseId", browseId)
        if (!params.isNullOrBlank()) body.put("params", params)
        val json = post("browse", body) ?: return emptyList()
        // The subscriptions feed carries a "Mas relevantes" shelf before
        // the recent uploads. Remember which videos sit in that shelf so
        // the UI can show the two sections apart, like YouTube.
        val relevantIds = mutableSetOf<String>()
        walk(json) { obj ->
            val shelf = obj.optJSONObject("richShelfRenderer")
                ?: obj.optJSONObject("shelfRenderer")
            if (shelf != null) {
                val title = textOf(shelf, "title").lowercase()
                if ("relev" in title) {
                    walk(shelf) { inner ->
                        inner.optString("videoId").takeIf(String::isNotBlank)
                            ?.let(relevantIds::add)
                        inner.optString("contentId").takeIf(String::isNotBlank)
                            ?.let(relevantIds::add)
                    }
                }
            }
        }
        val videos = mutableListOf<CatalogItem>()
        walk(json) { obj ->
            // Home/subscriptions shelves use videoRenderer, richItemRenderer
            // wrapping it, and lockupViewModel on newer responses. Channel
            // pages also use gridVideoRenderer.
            obj.optJSONObject("videoRenderer")?.let { parseVideo(it)?.let(videos::add) }
            obj.optJSONObject("gridVideoRenderer")?.let { parseVideo(it)?.let(videos::add) }
            // Liked / Watch later playlists use playlistVideoRenderer.
            obj.optJSONObject("playlistVideoRenderer")?.let { parseVideo(it)?.let(videos::add) }
            obj.optJSONObject("lockupViewModel")?.let { parseLockup(it)?.let(videos::add) }
            if (includeShorts) {
                obj.optJSONObject("reelItemRenderer")?.let { parseReel(it)?.let(videos::add) }
                obj.optJSONObject("shortsLockupViewModel")?.let { parseShortsLockup(it)?.let(videos::add) }
            }
        }
        return videos.distinctBy { it.stableId }.take(48).map { item ->
            if (item is CatalogItem.Song && item.track.id in relevantIds) {
                CatalogItem.Song(item.track.copy(videoRelevant = true))
            } else {
                item
            }
        }
    }

    internal fun context(): JSONObject {
        val client = JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", "2.20241201.00.00")
            .put("hl", "es-419")
            .put("gl", "MX")
            .put("timeZone", "America/Mexico_City")
            .put("utcOffsetMinutes", -360)
        val root = JSONObject().put("client", client)
        session()?.let { s ->
            if (s.visitorData.isNotBlank()) client.put("visitorData", s.visitorData)
            // The channel identity behind the cookie: without it the home
            // feed can come back generic instead of this account's own
            // recommendations.
            val onBehalf = s.dataSyncId.substringBefore("||").trim()
            if (onBehalf.isNotBlank()) {
                root.put("user", JSONObject().put("onBehalfOfUser", onBehalf))
            }
        }
        return root
    }

    internal fun signedIn(): Boolean = !session()?.cookie.isNullOrBlank()

    internal suspend fun post(endpoint: String, body: JSONObject): JSONObject? =
        withContext(Dispatchers.IO) {
            runCatching {
                val builder = Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/$endpoint?key=$WEB_KEY&prettyPrint=false")
                    .header("Content-Type", "application/json")
                    .header("X-YouTube-Client-Name", "1")
                    .header("X-YouTube-Client-Version", "2.20241201.00.00")
                    .header("Origin", ORIGIN)
                    .header("Referer", "$ORIGIN/")
                    .header("Accept-Language", "es-419,es;q=0.9")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                session()?.let { s ->
                    if (s.cookie.isNotBlank()) {
                        builder.header("Cookie", s.cookie)
                        sapisid(s.cookie)?.let { id ->
                            val ts = System.currentTimeMillis() / 1000
                            builder.header(
                                "Authorization",
                                "SAPISIDHASH ${ts}_${sha1("$ts $id $ORIGIN")}",
                            )
                        }
                        builder.header("X-Goog-AuthUser", s.accountIndex.toString())
                    }
                    if (s.visitorData.isNotBlank()) {
                        builder.header("X-Goog-Visitor-Id", s.visitorData)
                    }
                }
                http.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching null
                    response.body?.string()?.let { JSONObject(it) }
                }
            }.getOrNull()
        }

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

    internal fun walk(node: Any?, visit: (JSONObject) -> Unit) {
        when (node) {
            is JSONObject -> {
                visit(node)
                val keys = node.keys()
                while (keys.hasNext()) walk(node.opt(keys.next()), visit)
            }
            is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i), visit)
        }
    }

    internal fun textOf(obj: JSONObject?, vararg keys: String): String {
        if (obj == null) return ""
        for (key in keys) {
            val value = obj.optJSONObject(key) ?: continue
            value.optString("simpleText").takeIf(String::isNotBlank)?.let { return it }
            val runs = value.optJSONArray("runs") ?: continue
            val joined = buildString {
                for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
            if (joined.isNotBlank()) return joined
        }
        return ""
    }

    private fun bestThumb(thumbnails: JSONArray?): String {
        if (thumbnails == null) return ""
        var best = ""
        var bestWidth = -1
        for (i in 0 until thumbnails.length()) {
            val thumb = thumbnails.optJSONObject(i) ?: continue
            val width = thumb.optInt("width", 0)
            if (width >= bestWidth) {
                bestWidth = width
                best = thumb.optString("url")
            }
        }
        return if (best.startsWith("//")) "https:$best" else best
    }

    /** Duration badge text from the thumbnail overlays, when present. */
    private fun overlayDuration(renderer: JSONObject): String {
        var duration = ""
        walk(renderer.optJSONObject("thumbnailOverlays")) { obj ->
            if (duration.isBlank()) {
                duration = textOf(
                    obj.optJSONObject("thumbnailOverlayTimeStatusRenderer"), "text",
                )
            }
        }
        return duration
    }

    /**
     * Channel identity (id + avatar) behind one video card, for the
     * Suscripciones avatar row (20052). videoRenderer carries it in the
     * byline runs / channel thumbnail; lockupViewModel in the metadata
     * avatar + command runs. Blank when the payload omits it: the UI
     * then filters by channel name instead of opening the channel.
     */
    private fun channelIdentity(node: JSONObject?): Pair<String, String> {
        var id = ""
        var avatar = ""
        walk(node) { obj ->
            if (id.isBlank()) {
                val browseId = obj.optJSONObject("browseEndpoint")
                    ?.optString("browseId").orEmpty()
                if (browseId.startsWith("UC")) id = browseId
            }
            if (avatar.isBlank()) {
                val thumb = obj.optJSONObject("channelThumbnailWithLinkRenderer")
                    ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                    ?: obj.optJSONObject("decoratedAvatarViewModel")
                        ?.optJSONObject("avatar")?.optJSONObject("avatarViewModel")
                        ?.optJSONObject("image")?.optJSONArray("sources")
                if (thumb != null) avatar = bestThumb(thumb)
            }
        }
        return id to avatar
    }

    private fun parseVideo(renderer: JSONObject): CatalogItem? {
        val id = renderer.optString("videoId")
        if (id.isBlank()) return null
        val title = textOf(renderer, "title")
        if (title.isBlank()) return null
        val channel = textOf(renderer, "ownerText", "shortBylineText", "longBylineText")
        val thumb = bestThumb(renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))
            .ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" }
        val (channelId, channelAvatar) = channelIdentity(renderer)
        return CatalogItem.Song(
            Track(
                id = id,
                title = title,
                artist = channel,
                artistId = channelId,
                artists = if (channel.isBlank()) emptyList() else listOf(
                    Artist(id = channelId, name = channel, artworkUrl = channelAvatar),
                ),
                artworkUrl = thumb,
                musicVideoType = MUSIC_VIDEO_TYPE_UGC,
                musicVideoId = id,
                durationText = textOf(renderer, "lengthText")
                    .ifBlank { overlayDuration(renderer) },
                publishedText = textOf(renderer, "publishedTimeText"),
            ),
        )
    }

    private fun parseLockup(lockup: JSONObject): CatalogItem? {
        val id = lockup.optString("contentId")
        if (id.isBlank() || lockup.optString("contentType") != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val metadata = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val title = metadata?.optJSONObject("title")?.optString("content").orEmpty()
        if (title.isBlank()) return null
        val rows = metadata?.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")?.optJSONArray("metadataRows")
        var channel = ""
        var published = ""
        if (rows != null) {
            for (r in 0 until rows.length()) {
                val parts = rows.optJSONObject(r)?.optJSONArray("metadataParts") ?: continue
                for (i in 0 until parts.length()) {
                    val content = parts.optJSONObject(i)?.optJSONObject("text")
                        ?.optString("content").orEmpty()
                    if (content.isBlank()) continue
                    when {
                        r == 0 && i == 0 -> channel = content
                        // The age part reads "hace 55 min" / "4 hours ago";
                        // view counts sit in the same row and are skipped.
                        published.isBlank() && isAgeText(content) -> published = content
                    }
                }
            }
        }
        var duration = ""
        walk(lockup.optJSONObject("contentImage")) { obj ->
            if (duration.isBlank()) {
                duration = obj.optJSONObject("thumbnailBadgeViewModel")
                    ?.optString("text").orEmpty()
            }
        }
        val sources = lockup.optJSONObject("contentImage")
            ?.optJSONObject("thumbnailViewModel")?.optJSONObject("image")?.optJSONArray("sources")
        val thumb = bestThumb(sources).ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" }
        val (channelId, channelAvatar) = channelIdentity(metadata)
        return CatalogItem.Song(
            Track(
                id = id,
                title = title,
                artist = channel,
                artistId = channelId,
                artists = if (channel.isBlank()) emptyList() else listOf(
                    Artist(id = channelId, name = channel, artworkUrl = channelAvatar),
                ),
                artworkUrl = thumb,
                musicVideoType = MUSIC_VIDEO_TYPE_UGC,
                musicVideoId = id,
                durationText = duration,
                publishedText = published,
            ),
        )
    }

    /** True for payload age text such as "hace 1 dia" or "4 hours ago". */
    private fun isAgeText(text: String): Boolean {
        val lower = text.lowercase()
        return "hace " in lower || " ago" in lower ||
            lower.startsWith("transmitido") || lower.startsWith("streamed")
    }

    private fun parseReel(renderer: JSONObject): CatalogItem? {
        val id = renderer.optString("videoId")
        if (id.isBlank()) return null
        val title = textOf(renderer, "headline", "title").ifBlank { "Shorts" }
        val thumb = bestThumb(renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))
            .ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" }
        return CatalogItem.Song(
            Track(
                id = id,
                title = title,
                artist = "",
                artworkUrl = thumb,
                musicVideoType = MUSIC_VIDEO_TYPE_UGC,
                musicVideoId = id,
            ),
        )
    }

    private fun parseShortsLockup(lockup: JSONObject): CatalogItem? {
        // Newer Shorts shelves: the video id lives in the tap command's
        // reelWatchEndpoint, title/channel in the overlay metadata.
        var id = ""
        walk(lockup) { obj ->
            if (id.isBlank()) {
                obj.optJSONObject("reelWatchEndpoint")?.optString("videoId")
                    ?.takeIf(String::isNotBlank)?.let { id = it }
            }
        }
        if (id.isBlank()) return null
        val overlay = lockup.optJSONObject("overlayMetadata")
        val title = overlay?.optJSONObject("primaryText")?.optString("content")
            .orEmpty().ifBlank { "Shorts" }
        val channel = overlay?.optJSONObject("secondaryText")?.optString("content").orEmpty()
        val sources = lockup.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("thumbnailViewModel")?.optJSONObject("image")?.optJSONArray("sources")
            ?: lockup.optJSONObject("thumbnailViewModel")?.optJSONObject("image")?.optJSONArray("sources")
        val thumb = bestThumb(sources).ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" }
        return CatalogItem.Song(
            Track(
                id = id,
                title = title,
                artist = channel,
                artworkUrl = thumb,
                musicVideoType = MUSIC_VIDEO_TYPE_UGC,
                musicVideoId = id,
            ),
        )
    }

    private fun parseChannel(renderer: JSONObject): CatalogItem? {
        val id = renderer.optString("channelId")
        val title = textOf(renderer, "title")
        if (id.isBlank() || title.isBlank()) return null
        val thumb = bestThumb(renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))
        return CatalogItem.Performer(Artist(id = id, name = title, artworkUrl = thumb))
    }

    private companion object {
        const val ORIGIN = "https://www.youtube.com"
        // InnerTube params for a channel's Videos tab.
        const val CHANNEL_VIDEOS_PARAMS = "EgZ2aWRlb3PyBgQKAjoA"
        // Public InnerTube WEB client key, the same one youtube.com ships.
        const val WEB_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    }
}

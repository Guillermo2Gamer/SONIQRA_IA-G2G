package dev.sfg.orchard.mobile.youtube

import org.json.JSONObject

/** Like state and counts for one normal-YouTube video or Short. */
data class VideoSocial(
    val likeCountText: String = "",
    val liked: Boolean = false,
    val commentCountText: String = "",
    val signedIn: Boolean = false,
)

data class VideoComment(
    val author: String,
    val text: String,
    val publishedText: String = "",
    val likeCountText: String = "",
)

/**
 * Like and comments for normal YouTube through the same authenticated
 * InnerTube WEB session as the feeds. Writes only report success when the
 * endpoint answers with a real payload; a session that cannot write gets
 * a plain false, never a faked success.
 */
class YouTubeVideoSocial(private val client: YouTubeNormalClient) {
    // createCommentParams per video, captured from its watch page; the
    // comment endpoint refuses to post without them.
    private val commentParams = mutableMapOf<String, String>()

    suspend fun social(videoId: String): VideoSocial {
        val json = next(videoId) ?: return VideoSocial(signedIn = client.signedIn())
        captureCommentParams(videoId, json)
        var likeCount = ""
        var liked = false
        var commentCount = ""
        client.walk(json) { obj ->
            obj.optJSONObject("segmentedLikeDislikeButtonViewModel")?.let { seg ->
                val like = seg.optJSONObject("likeButtonViewModel")
                    ?.optJSONObject("likeButtonViewModel")
                if (like != null) {
                    if (likeCount.isBlank()) {
                        likeCount = like.optJSONObject("toggleButtonViewModel")
                            ?.optJSONObject("toggleButtonViewModel")
                            ?.optJSONObject("defaultButtonViewModel")
                            ?.optJSONObject("buttonViewModel")?.optString("title").orEmpty()
                    }
                    if (like.optBoolean("isToggled")) liked = true
                }
            }
            obj.optJSONObject("likeButtonRenderer")?.let { renderer ->
                if (renderer.optString("likeStatus") == "LIKE") liked = true
                if (likeCount.isBlank()) {
                    likeCount = client.textOf(
                        renderer.optJSONObject("likeCountWithLikeText")
                            ?.let { JSONObject().put("t", it) }, "t",
                    )
                }
            }
            obj.optJSONObject("commentsEntryPointHeaderRenderer")?.let { header ->
                if (commentCount.isBlank()) {
                    commentCount = client.textOf(header, "commentCount")
                }
            }
            obj.optJSONObject("commentCountViewModel")?.let { count ->
                if (commentCount.isBlank()) {
                    commentCount = count.optString("commentCount")
                }
            }
        }
        return VideoSocial(
            likeCountText = likeCount,
            liked = liked,
            commentCountText = commentCount,
            signedIn = client.signedIn(),
        )
    }

    /** Likes or un-likes with the account session; true only on a real answer. */
    suspend fun setLiked(videoId: String, liked: Boolean): Boolean {
        if (!client.signedIn()) return false
        val body = JSONObject()
            .put("context", client.context())
            .put("target", JSONObject().put("videoId", videoId))
        val json = client.post(if (liked) "like/like" else "like/removelike", body)
        return json != null && json.length() > 0
    }

    /** First page of comments, newest relevance order YouTube returns. */
    suspend fun comments(videoId: String): List<VideoComment> {
        val page = next(videoId) ?: return emptyList()
        captureCommentParams(videoId, page)
        val token = commentsContinuation(page) ?: return parseComments(page)
        val body = JSONObject()
            .put("context", client.context())
            .put("continuation", token)
        val json = client.post("next", body) ?: return emptyList()
        captureCommentParams(videoId, json)
        return parseComments(json)
    }

    /**
     * Posts a comment as the signed-in account. True only when the create
     * endpoint answers with the created comment or its actions.
     */
    suspend fun postComment(videoId: String, text: String): Boolean {
        if (!client.signedIn() || text.isBlank()) return false
        if (commentParams[videoId].isNullOrBlank()) {
            next(videoId)?.let { captureCommentParams(videoId, it) }
        }
        val params = commentParams[videoId] ?: return false
        val body = JSONObject()
            .put("context", client.context())
            .put("createCommentParams", params)
            .put("commentText", text.trim())
        val json = client.post("comment/create_comment", body) ?: return false
        var created = false
        client.walk(json) { obj ->
            if (obj.has("commentRenderer") || obj.has("commentViewModel") ||
                obj.has("createCommentAction") || obj.has("reloadContinuationItemsCommand")
            ) {
                created = true
            }
        }
        return created
    }

    private suspend fun next(videoId: String): JSONObject? {
        val body = JSONObject()
            .put("context", client.context())
            .put("videoId", videoId)
            .put("racyCheckOk", true)
            .put("contentCheckOk", true)
        return client.post("next", body)
    }

    private fun captureCommentParams(videoId: String, json: JSONObject) {
        client.walk(json) { obj ->
            obj.optJSONObject("createCommentEndpoint")
                ?.optString("createCommentParams")
                ?.takeIf(String::isNotBlank)
                ?.let { commentParams[videoId] = it }
        }
    }

    /** Continuation token of the comments section, when the page carries one. */
    private fun commentsContinuation(json: JSONObject): String? {
        var token: String? = null
        client.walk(json) { obj ->
            val section = obj.optJSONObject("itemSectionRenderer") ?: return@walk
            if (section.optString("sectionIdentifier") != "comment-item-section") return@walk
            client.walk(section) { inner ->
                inner.optJSONObject("continuationEndpoint")?.optString("token")
                    ?.takeIf(String::isNotBlank)?.let { token = it }
            }
        }
        return token
    }

    private fun parseComments(json: JSONObject): List<VideoComment> {
        val comments = mutableListOf<VideoComment>()
        client.walk(json) { obj ->
            obj.optJSONObject("commentRenderer")?.let { renderer ->
                val text = client.textOf(renderer, "contentText")
                if (text.isNotBlank()) {
                    comments += VideoComment(
                        author = client.textOf(renderer, "authorText"),
                        text = text,
                        publishedText = client.textOf(renderer, "publishedTimeText"),
                        likeCountText = client.textOf(renderer, "voteCount"),
                    )
                }
            }
            obj.optJSONObject("commentViewModel")?.let { view ->
                val text = view.optJSONObject("content")?.optString("content").orEmpty()
                if (text.isNotBlank()) {
                    comments += VideoComment(
                        author = view.optJSONObject("authorText")
                            ?.optString("content").orEmpty(),
                        text = text,
                        publishedText = view.optJSONObject("publishedTimeText")
                            ?.optString("content").orEmpty(),
                        likeCountText = view.optString("likeCountLiked")
                            .ifBlank { view.optString("likeCountNotliked") },
                    )
                }
            }
        }
        return comments.distinctBy { it.author + it.text }.take(40)
    }
}

package dev.sfg.orchard.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.mobile.ui.components.soniqraFocus
import dev.sfg.orchard.mobile.ui.components.tr
import dev.sfg.orchard.mobile.ui.theme.CanopyColors
import dev.sfg.orchard.mobile.ui.theme.LocalAccent
import dev.sfg.orchard.mobile.youtube.VideoComment
import dev.sfg.orchard.mobile.youtube.VideoSocial
import kotlinx.coroutines.launch

/** Like/comments actions for the YouTube space, wired from the view model. */
class VideoSocialActions(
    val load: suspend (String) -> VideoSocial,
    val setLiked: suspend (String, Boolean) -> Boolean,
    val comments: suspend (String) -> List<VideoComment>,
    val postComment: suspend (String, String) -> Boolean,
)

internal val LocalVideoSocial = compositionLocalOf<VideoSocialActions?> { null }

/**
 * Me gusta + Comentarios under a playing video. The like only flips after
 * the endpoint confirms; a session that cannot write says so plainly.
 */
@Composable
internal fun VideoSocialBar(videoId: String) {
    val actions = LocalVideoSocial.current ?: return
    var social by remember(videoId) { mutableStateOf<VideoSocial?>(null) }
    var busy by remember(videoId) { mutableStateOf(false) }
    var showComments by remember(videoId) { mutableStateOf(false) }
    var message by remember(videoId) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(videoId) {
        social = runCatching { actions.load(videoId) }.getOrNull()
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val liked = social?.liked == true
            SocialPill(
                icon = if (liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                label = listOf(
                    tr("Me gusta", "Like"),
                    social?.likeCountText.orEmpty(),
                ).filter(String::isNotBlank).joinToString(" · "),
                active = liked,
            ) {
                if (busy) return@SocialPill
                busy = true
                scope.launch {
                    val target = !liked
                    val ok = runCatching { actions.setLiked(videoId, target) }
                        .getOrDefault(false)
                    if (ok) {
                        social = social?.copy(liked = target)
                        message = ""
                    } else {
                        message = tr(
                            "No se pudo con tu sesión actual. Revisa que estés iniciado en YouTube.",
                            "Your current session could not do that. Check you are signed in to YouTube.",
                        )
                    }
                    busy = false
                }
            }
            SocialPill(
                icon = Icons.Rounded.ChatBubbleOutline,
                label = listOf(
                    tr("Comentarios", "Comments"),
                    social?.commentCountText.orEmpty(),
                ).filter(String::isNotBlank).joinToString(" · "),
                active = showComments,
            ) { showComments = !showComments }
        }
        if (message.isNotBlank()) {
            Text(
                message,
                color = CanopyColors.MutedStrong,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (showComments) {
            Spacer(Modifier.height(10.dp))
            CommentsPanel(videoId)
        }
    }
}

@Composable
private fun SocialPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(
                if (active) LocalAccent.current
                else Color.White.copy(alpha = 0.10f),
            )
            .soniqraFocus(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (active) Color.Black else CanopyColors.Text,
            modifier = Modifier.size(18.dp),
        )
        Text(
            label,
            color = if (active) Color.Black else CanopyColors.Text,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
    }
}

/** Readable comments plus the box to post one as the signed-in account. */
@Composable
internal fun CommentsPanel(videoId: String, onClose: (() -> Unit)? = null) {
    val actions = LocalVideoSocial.current ?: return
    var comments by remember(videoId) { mutableStateOf<List<VideoComment>?>(null) }
    var draft by remember(videoId) { mutableStateOf("") }
    var posting by remember(videoId) { mutableStateOf(false) }
    var message by remember(videoId) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(videoId) {
        comments = runCatching { actions.comments(videoId) }.getOrDefault(emptyList())
    }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("Comentarios", "Comments"),
                color = CanopyColors.Text,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
            if (onClose != null) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .soniqraFocus(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = tr("Cerrar", "Close"),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            comments == null -> Text(
                tr("Cargando comentarios…", "Loading comments…"),
                color = CanopyColors.MutedStrong,
                fontSize = 13.sp,
            )
            comments!!.isEmpty() -> Text(
                tr(
                    "No salieron comentarios todavía.",
                    "No comments came back yet.",
                ),
                color = CanopyColors.MutedStrong,
                fontSize = 13.sp,
            )
            else -> Column(
                Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                comments!!.forEach { comment ->
                    Column {
                        Text(
                            listOf(comment.author, comment.publishedText)
                                .filter(String::isNotBlank).joinToString(" · "),
                            color = CanopyColors.MutedStrong,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(comment.text, color = CanopyColors.Text, fontSize = 14.sp)
                        if (comment.likeCountText.isNotBlank()) {
                            Text(
                                "♥ ${comment.likeCountText}",
                                color = CanopyColors.MutedStrong,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = {
                    Text(
                        tr("Escribe un comentario…", "Write a comment…"),
                        color = CanopyColors.MutedStrong,
                    )
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.08f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                    focusedTextColor = CanopyColors.Text,
                    unfocusedTextColor = CanopyColors.Text,
                    focusedIndicatorColor = LocalAccent.current,
                    unfocusedIndicatorColor = Color.White.copy(alpha = 0.25f),
                ),
            )
            Box(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(LocalAccent.current)
                    .soniqraFocus(RoundedCornerShape(999.dp))
                    .clickable {
                        if (posting || draft.isBlank()) return@clickable
                        posting = true
                        scope.launch {
                            val ok = runCatching {
                                actions.postComment(videoId, draft)
                            }.getOrDefault(false)
                            if (ok) {
                                draft = ""
                                message = tr(
                                    "Comentario publicado.",
                                    "Comment posted.",
                                )
                                comments = runCatching { actions.comments(videoId) }
                                    .getOrDefault(comments.orEmpty())
                            } else {
                                message = tr(
                                    "No se pudo comentar con tu sesión actual.",
                                    "Your current session could not post the comment.",
                                )
                            }
                            posting = false
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    if (posting) "…" else tr("Comentar", "Comment"),
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
        if (message.isNotBlank()) {
            Text(
                message,
                color = CanopyColors.MutedStrong,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Round like button for the Shorts action rail. */
@Composable
internal fun ShortsLikeButton(videoId: String) {
    val actions = LocalVideoSocial.current ?: return
    var social by remember(videoId) { mutableStateOf<VideoSocial?>(null) }
    var busy by remember(videoId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(videoId) {
        social = runCatching { actions.load(videoId) }.getOrNull()
    }
    val liked = social?.liked == true
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(52.dp).clip(CircleShape)
                .background(
                    if (liked) LocalAccent.current
                    else Color.Black.copy(alpha = 0.45f),
                )
                .soniqraFocus(CircleShape)
                .clickable {
                    if (busy) return@clickable
                    busy = true
                    scope.launch {
                        val target = !liked
                        if (runCatching { actions.setLiked(videoId, target) }
                                .getOrDefault(false)
                        ) {
                            social = social?.copy(liked = target)
                        }
                        busy = false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                contentDescription = tr("Me gusta", "Like"),
                tint = if (liked) Color.Black else Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            social?.likeCountText?.takeIf(String::isNotBlank)
                ?: tr("Me gusta", "Like"),
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

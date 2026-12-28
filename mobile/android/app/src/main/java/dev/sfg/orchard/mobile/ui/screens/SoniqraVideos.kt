package dev.sfg.orchard.mobile.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.sfg.orchard.mobile.model.CatalogItem
import dev.sfg.orchard.mobile.ui.components.ArtworkTile
import dev.sfg.orchard.mobile.ui.components.soniqraFocus
import dev.sfg.orchard.mobile.ui.theme.CanopyColors
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

/**
 * YouTube space, separate from YouTube Music: its own header, a button back to
 * YouTube Music, real video suggestions and an embedded player that actually
 * plays the video inside SONIQRA's interface.
 */
@Composable
internal fun SoniqraVideosSpace(
    items: List<CatalogItem>,
    loading: Boolean,
    onBackToMusic: () -> Unit,
) {
    val videos = items.filterIsInstance<CatalogItem.Song>()
    var playingId by remember { mutableStateOf<String?>(null) }
    val playing = videos.firstOrNull { videoEmbedId(it) == playingId }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "YouTube",
                color = CanopyColors.Text,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LocalAccent.current)
                    .soniqraFocus(RoundedCornerShape(999.dp))
                    .clickable(onClick = onBackToMusic)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text("YouTube Music", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        Text(
            "Videos, no solo audio. Toca uno y se reproduce aquí.",
            color = CanopyColors.MutedStrong,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 14.dp),
        )

        if (playing != null) {
            YouTubeEmbedPlayer(videoEmbedId(playing))
            Text(
                playing.title,
                color = CanopyColors.Text,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                playing.track.artist,
                color = CanopyColors.MutedStrong,
                fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }

        when {
            loading && videos.isEmpty() -> Text(
                "Cargando videos…",
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            videos.isEmpty() -> Text(
                "No salieron videos todavía. Revisa tu conexión y vuelve a tocar el botón de Videos.",
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            else -> BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth >= 720.dp) 3 else 2
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    videos.chunked(columns).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowItems.forEach { item ->
                                VideoCard(
                                    item = item,
                                    selected = videoEmbedId(item) == playingId,
                                    modifier = Modifier.weight(1f),
                                ) { playingId = videoEmbedId(item) }
                            }
                            repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun videoEmbedId(item: CatalogItem.Song): String =
    item.track.musicVideoId.ifBlank { item.track.id }

@Composable
private fun VideoCard(
    item: CatalogItem.Song,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (selected) Modifier.border(2.dp, LocalAccent.current, RoundedCornerShape(14.dp))
                else Modifier
            )
            .soniqraFocus(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            ArtworkTile(item.artworkUrl, item.title, Modifier.fillMaxSize(), 12)
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Reproducir video",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Text(
            item.title,
            color = CanopyColors.Text,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            item.track.artist,
            color = CanopyColors.MutedStrong,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeEmbedPlayer(videoId: String) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            webView?.let {
                it.loadUrl("about:blank")
                it.destroy()
            }
            webView = null
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    setBackgroundColor(android.graphics.Color.BLACK)
                    webView = this
                    loadUrl(embedUrl(videoId))
                }
            },
            update = { view ->
                if (view.tag != videoId) {
                    view.tag = videoId
                    view.loadUrl(embedUrl(videoId))
                }
            },
        )
    }
}

private fun embedUrl(videoId: String): String =
    "https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&rel=0"

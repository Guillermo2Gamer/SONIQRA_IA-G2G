package dev.sfg.orchard.mobile.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

private val IslandDownloadGreen = Color(0xFF1ED760)

/**
 * Mini island centered on the notch (portrait only, wired by the caller).
 *
 * Only the outline turns green, and only while a download is running: the
 * green segment fills with the download progress (never the song progress).
 * When no download is active — including right after one finishes — the
 * whole outline goes back to the chosen theme accent colour.
 * It overlays the top center and never moves the status pill.
 */
@Composable
fun SoniqraMiniIsland(
    title: String,
    artworkUrl: String,
    /** Aggregate download progress 0f..1f, or null when nothing is downloading. */
    downloadProgress: Float?,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val downloading = downloadProgress != null
    // While downloading the segment tracks the download; once it finishes the
    // outline completes and its colour eases back to the theme accent.
    // A fresh download snaps to its real progress instead of sweeping back
    // down from the completed outline.
    val animatedProgress = remember { Animatable(1f) }
    var wasDownloading by remember { mutableStateOf(false) }
    LaunchedEffect(downloadProgress) {
        val justStarted = downloading && !wasDownloading
        wasDownloading = downloading
        val target = (downloadProgress ?: 1f).coerceIn(0f, 1f)
        if (justStarted) {
            animatedProgress.snapTo(target)
        } else {
            animatedProgress.animateTo(target, tween(450))
        }
    }
    val animated = animatedProgress.value
    val segmentColor by animateColorAsState(
        targetValue = if (downloading) IslandDownloadGreen else accent,
        animationSpec = tween(450),
        label = "IslandOutlineColor",
    )
    Box(
        modifier
            .padding(top = 6.dp)
            .widthIn(min = 150.dp, max = 230.dp)
            .height(38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.92f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = 2.5.dp.toPx()
            val inset = stroke / 2f
            val rectSize = Size(size.width - stroke, size.height - stroke)
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            // Faint theme outline underneath, so the green has somewhere to fill.
            drawRoundRect(
                color = accent.copy(alpha = 0.30f),
                topLeft = Offset(inset, inset),
                size = rectSize,
                cornerRadius = radius,
                style = Stroke(stroke),
            )
            // Outline segment: green download progress while downloading,
            // the full theme outline when idle/finished.
            val path = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = inset, top = inset,
                        right = inset + rectSize.width, bottom = inset + rectSize.height,
                        cornerRadius = radius,
                    ),
                )
            }
            val measure = PathMeasure()
            measure.setPath(path, false)
            val segment = Path()
            if (measure.getSegment(0f, measure.length * animated, segment, true)) {
                drawPath(segment, segmentColor, style = Stroke(stroke))
            }
        }
        Row(
            Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkTile(artworkUrl, title, Modifier.size(24.dp).clip(CircleShape), 999)
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (downloading) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "↓ ${(animated * 100).toInt()}%",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            } else if (!isPlaying) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "❚❚",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

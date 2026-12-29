package dev.sfg.orchard.mobile.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

private val IslandDownloadGreen = Color(0xFF1ED760)

/**
 * Outline of the single top pill (status + mini island integrated, never
 * two pills stacked on each other). Only the outline turns green, and only
 * while a download is running: the green segment fills with the download
 * progress (never the song progress). When no download is active —
 * including right after one finishes — the whole outline goes back to the
 * chosen theme accent colour.
 */
@Composable
fun IslandPillOutline(downloadProgress: Float?, modifier: Modifier = Modifier, cornerRadius: androidx.compose.ui.unit.Dp? = null) {
    val accent = LocalAccent.current
    // At 100% the download is done: outline returns to the theme accent
    // even if the finished item lingers in the downloads list.
    val downloading = downloadProgress != null && downloadProgress < 1f
    // While downloading the segment tracks the download; once it finishes the
    // outline completes and its colour eases back to the theme accent.
    // A fresh download snaps to its real progress instead of sweeping back
    // down from the completed outline.
    val animatedProgress = remember { Animatable(1f) }
    var wasDownloading by remember { mutableStateOf(false) }
    // Green stays until the segment has visibly completed the WHOLE
    // perimeter (bottom edge included). Downloads report their last tick
    // below 100% and then vanish, so on finish the segment first fills to
    // exactly 1f in green and only then eases back to the theme accent —
    // never a gap at the bottom, never stuck green at 100%.
    var showGreen by remember { mutableStateOf(false) }
    LaunchedEffect(downloadProgress) {
        if (downloading) {
            val justStarted = !wasDownloading
            wasDownloading = true
            showGreen = true
            val target = (downloadProgress ?: 1f).coerceIn(0f, 1f)
            if (justStarted) {
                animatedProgress.snapTo(target)
            } else {
                animatedProgress.animateTo(target, tween(450))
            }
        } else if (wasDownloading) {
            wasDownloading = false
            animatedProgress.animateTo(1f, tween(350))
            showGreen = false
        } else {
            animatedProgress.snapTo(1f)
            showGreen = false
        }
    }
    val animated = animatedProgress.value
    val segmentColor by animateColorAsState(
        targetValue = if (showGreen) IslandDownloadGreen else accent,
        animationSpec = tween(450),
        label = "IslandOutlineColor",
    )
    Canvas(modifier) {
        val stroke = 2.5.dp.toPx()
        val inset = stroke / 2f
        val rectSize = Size(size.width - stroke, size.height - stroke)
        // Clamp to the inset rect: a radius past half its height (the pill
        // default) distorts the arcs and the bottom edge never lines up.
        val r = (cornerRadius?.toPx() ?: (size.height / 2f))
            .coerceAtMost(minOf(rectSize.width, rectSize.height) / 2f)
        val radius = CornerRadius(r, r)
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
        if (animated >= 0.999f) {
            // Completed: draw the full closed perimeter so no join gap is
            // left anywhere, bottom included.
            drawPath(path, segmentColor, style = Stroke(stroke))
        } else {
            val measure = PathMeasure()
            measure.setPath(path, false)
            val segment = Path()
            if (measure.getSegment(0f, measure.length * animated, segment, true)) {
                drawPath(segment, segmentColor, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
    }
}

/**
 * Mini-island content (cover, title, download %) living inside the same
 * pill as the clock / Wi-Fi / battery, to their right — one pill, nothing
 * overlapping the status information.
 */
@Composable
fun MiniIslandContent(
    title: String,
    artworkUrl: String,
    /** Aggregate download progress 0f..1f, or null when nothing is downloading. */
    downloadProgress: Float?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        ArtworkTile(artworkUrl, title, Modifier.size(24.dp).clip(CircleShape), 999)
        Spacer(Modifier.width(7.dp))
        Text(
            title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (downloadProgress != null) {
            Spacer(Modifier.width(7.dp))
            Text(
                if (downloadProgress >= 1f) "✓ 100%" else "↓ ${(downloadProgress.coerceIn(0f, 1f) * 100).toInt()}%",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        } else if (!isPlaying) {
            Spacer(Modifier.width(7.dp))
            Text(
                "❚❚",
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

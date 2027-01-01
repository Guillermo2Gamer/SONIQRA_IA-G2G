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

package dev.sfg.orchard.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import dev.sfg.orchard.mobile.ui.scroll.OrchardLazyColumn as LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.sfg.orchard.mobile.download.DownloadItem
import dev.sfg.orchard.mobile.download.DownloadStatus
import dev.sfg.orchard.mobile.model.Track
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import dev.sfg.orchard.mobile.ui.motion.pressScale
import dev.sfg.orchard.mobile.ui.motion.riseIn
import dev.sfg.orchard.mobile.ui.components.ArtworkTile
import dev.sfg.orchard.mobile.ui.components.ExplicitBadge
import dev.sfg.orchard.mobile.ui.components.MessagePanel
import dev.sfg.orchard.mobile.ui.components.OrchardChromeHeight
import dev.sfg.orchard.mobile.ui.theme.CanopyColors
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

@Composable
fun DownloadsScreen(
    downloads: List<DownloadItem>,
    totalBytesUsed: Long,
    onPlay: (Track) -> Unit,
    onRemoveDownload: (String) -> Unit,
) {
    val completed = downloads.filter { it.status == DownloadStatus.COMPLETED }
    val active = downloads.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
    val failed = downloads.filter { it.status == DownloadStatus.FAILED }
    // SONIQRA 20054: a downloaded video plays in SONIQRA's own
    // internal player, never in an external "Abrir con" app.
    var playingVideo by remember { mutableStateOf<DownloadItem?>(null) }
    playingVideo?.let { item ->
        DownloadedVideoPlayer(item = item, onClose = { playingVideo = null })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = OrchardChromeHeight),
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 12.dp)) {
                Text(
                    "Descargas",
                    style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold),
                    color = CanopyColors.Text,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Canciones y videos sin conexión • ${formatStorageSize(totalBytesUsed)} usado",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CanopyColors.Muted,
                )
            }
        }

        if (active.isNotEmpty()) {
            item {
                Text(
                    "DESCARGANDO (${active.size})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = LocalAccent.current,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(active, key = { "active_${it.track.id}" }) { item ->
                DownloadingRow(item = item, onCancel = { onRemoveDownload(item.track.id) }, modifier = Modifier.animateItem())
            }
        }

        if (completed.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    "DESCARGADO (${completed.size})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = CanopyColors.Muted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(completed, key = { "completed_${it.track.id}" }) { item ->
                DownloadedTrackRow(
                    modifier = Modifier.animateItem().riseIn(cascadeOnScroll = true),
                    item = item,
                    onPlay = {
                        // A downloaded video is one MP4 on disk: play
                        // it offline in SONIQRA's own player (20054),
                        // never via an external ACTION_VIEW chooser.
                        val file = java.io.File(item.filePath)
                        if (item.mimeType.startsWith("video/") && file.exists()) {
                            playingVideo = item
                        } else {
                            onPlay(item.track)
                        }
                    },
                    onDelete = { onRemoveDownload(item.track.id) },
                )
            }
        } else if (active.isEmpty() && failed.isEmpty()) {
            item {
                MessagePanel(
                    title = "Sin descargas todavía",
                    message = "Descarga una canción o un video y aquí verás su progreso.",
                )
            }
        }

        if (failed.isNotEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                Text(
                    "CON ERROR (${failed.size})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(failed, key = { "failed_${it.track.id}" }) { item ->
                DownloadingRow(item = item, onCancel = { onRemoveDownload(item.track.id) }, modifier = Modifier.animateItem())
            }
        }
    }
}

@Composable
internal fun DownloadedTrackRow(
    item: DownloadItem,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onPlay,
        color = androidx.compose.ui.graphics.Color.Transparent,
        interactionSource = source,
        modifier = modifier.fillMaxWidth().pressScale(source, 0.97f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkTile(item.track.artworkUrl, item.track.title, Modifier.size(48.dp), 8)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = CanopyColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.track.explicit) {
                        Spacer(Modifier.width(6.dp))
                        ExplicitBadge()
                    }
                }
                Text(
                    "${item.track.artist} • ${formatStorageSize(item.bytesDownloaded)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = CanopyColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play offline", tint = CanopyColors.Text)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete download", tint = CanopyColors.Muted)
            }
        }
    }
}

@Composable
internal fun DownloadingRow(
    item: DownloadItem,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Progress arrives in coarse chunks; glide between them.
    val progress by animateFloatAsState(item.progress, tween(450), label = "DownloadProgress")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkTile(item.track.artworkUrl, item.track.title, Modifier.size(48.dp), 8)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = CanopyColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.track.explicit) {
                    Spacer(Modifier.width(6.dp))
                    ExplicitBadge()
                }
            }
            Spacer(Modifier.height(4.dp))
            if (item.status == DownloadStatus.DOWNLOADING) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = LocalAccent.current,
                    trackColor = CanopyColors.Rule,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append("${(item.progress * 100).toInt()}%")
                        if (item.totalBytes > 0) {
                            append(" • ${formatStorageSize(item.bytesDownloaded)} de ${formatStorageSize(item.totalBytes)}")
                        } else if (item.bytesDownloaded > 0) {
                            append(" • ${formatStorageSize(item.bytesDownloaded)}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalAccent.current,
                    fontWeight = FontWeight.Bold,
                )
            } else if (item.status == DownloadStatus.FAILED) {
                Text(
                    item.errorMessage.ifBlank { "La descarga falló" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                )
            } else {
                Text(
                    "En cola…",
                    style = MaterialTheme.typography.bodySmall,
                    color = CanopyColors.Muted,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = onCancel) {
            Icon(Icons.Rounded.Delete, contentDescription = "Cancelar download", tint = CanopyColors.Muted)
        }
    }
}


@Composable
private fun DownloadedVideoPlayer(item: DownloadItem, onClose: () -> Unit) {
    val context = LocalContext.current
    val player = remember(item.filePath) {
        androidx.media3.exoplayer.ExoPlayer.Builder(context.applicationContext)
            .build().apply {
                setMediaItem(
                    androidx.media3.common.MediaItem.fromUri(
                        android.net.Uri.fromFile(java.io.File(item.filePath)),
                    ),
                )
                prepare()
                playWhenReady = true
            }
    }
    DisposableEffect(player) {
        onDispose {
            player.stop()
            player.release()
        }
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    androidx.media3.ui.PlayerView(ctx).apply {
                        this.player = player
                        useController = true
                        resizeMode =
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { view -> view.player = player },
            )
            Text(
                item.track.title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.TopStart)
                    .padding(start = 64.dp, end = 16.dp, top = 18.dp),
            )
            Box(
                Modifier.align(Alignment.TopStart)
                    .padding(14.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = Color.White, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

internal fun formatStorageSize(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes.toDouble() / (1024 * 1024)
    return if (mb >= 1000) {
        String.format(java.util.Locale.getDefault(), "%.1f GB", mb / 1024)
    } else {
        String.format(java.util.Locale.getDefault(), "%.1f MB", mb)
    }
}

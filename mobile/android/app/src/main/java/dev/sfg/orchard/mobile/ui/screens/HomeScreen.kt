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

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import dev.sfg.orchard.mobile.ui.components.ArtworkTile
import dev.sfg.orchard.mobile.ui.scroll.OrchardLazyColumn as LazyColumn
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.sfg.orchard.mobile.model.BuiltInHomeSection
import dev.sfg.orchard.mobile.model.CatalogItem
import dev.sfg.orchard.mobile.model.LoadState
import dev.sfg.orchard.mobile.model.Track
import dev.sfg.orchard.mobile.ui.components.HomeSectionShimmer
import dev.sfg.orchard.mobile.ui.components.MessagePanel
import dev.sfg.orchard.mobile.ui.components.OrchardChromeHeight
import dev.sfg.orchard.mobile.ui.theme.CanopyColors

@Composable
fun HomeScreen(data: HomeData) {
    if (dev.sfg.orchard.mobile.ui.foldable.isFoldableOrWideLayout()) {
        dev.sfg.orchard.mobile.ui.foldable.FoldableHomeScreen(data)
        return
    }
    HomeSectionSheet(data)

    val actions = data.actions
    val offline = data.offline
    val spotlight = data.spotlight
    val downloadedTracks = data.downloadedTracks
    val homeFilter = SoniqraHomeFilterState.current
    var podcastSuggestions by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    // Feed lives in shared state: rotating swaps this composition for
    // the other orientation's, and the page must not reload from zero.
    var videoFeed by dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.feed
    var videosLoading by dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.feedLoading
    // Floating PiP on category change (20055): switching from Videos
    // to Música/Podcasts/DJ IA keeps the video floating; back to
    // Videos docks it inline again.
    LaunchedEffect(homeFilter) {
        if (dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.playingId.value != null) {
            dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.floating.value =
                homeFilter != SoniqraHomeFilter.VIDEOS ||
                    dev.sfg.orchard.mobile.ui.screens.SoniqraYouTubeTabState.current !=
                    dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.playingTab.value
        }
    }
    LaunchedEffect(homeFilter) {
        if (homeFilter == SoniqraHomeFilter.PODCASTS && podcastSuggestions.isEmpty()) {
            podcastSuggestions = actions.fetchPodcasts?.invoke().orEmpty()
        }
        if (homeFilter == SoniqraHomeFilter.VIDEOS && !dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.feedLoaded.value && videoFeed.home.isEmpty() && videoFeed.subscriptions.isEmpty()) {
            videosLoading = true
            videoFeed = actions.fetchVideos?.invoke() ?: VideoFeed()
            dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.feedLoaded.value =
                videoFeed.home.isNotEmpty() || videoFeed.subscriptions.isNotEmpty()
            videosLoading = false
        }
    }

    // Card style shared by several rails.
    val collectionCard: @Composable (CatalogItem) -> Unit = { item ->
        GlassRecentlyPlayedCard(item = item, onClick = { data.open(item) })
    }
    val artistCard: @Composable (CatalogItem) -> Unit = { item ->
        CircularArtistCard(item = item, onClick = { data.open(item) })
    }
    val rankedRow: @Composable (Int, Track) -> Unit = { index, track ->
        RankedSongRow(
            rank = index + 1,
            track = track,
            liked = data.isLiked(track),
            onPlay = { actions.play(track) },
            onToggleLike = { actions.toggleLike(track) },
            onPlayNext = actions.playNext,
            onAddToQueue = actions.addToQueue,
            onAddToPlaylist = actions.addToPlaylist,
            onShare = actions.share,
        )
    }
    val quickPickRow: @Composable (Track) -> Unit = { track ->
        RankedSongRow(
            track = track,
            liked = data.isLiked(track),
            onPlay = { (actions.startMix ?: actions.play)(track) },
            onToggleLike = { actions.toggleLike(track) },
            onPlayNext = actions.playNext,
            onAddToQueue = actions.addToQueue,
            onAddToPlaylist = actions.addToPlaylist,
            onShare = actions.share,
        )
    }

    // Shorts immersive: no masthead, no Editar inicio, no page scroll.
    if (soniqraShortsImmersive()) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            SoniqraVideosSpace(
                feed = videoFeed,
                loading = videosLoading,
                onSearch = actions.searchVideos,
                onOpenChannel = actions.fetchChannelVideos,
                onFetchAccount = actions.fetchVideoAccount,
                onFetchSection = actions.fetchVideoSection,
                onDownloadAudio = actions.downloadAudio,
                onDownloadVideo = actions.downloadVideo,
                onResolveVideo = actions.resolveVideoStream,
                onVideoSocial = actions.videoSocial,
                onPauseMusic = actions.pauseMusic,
            )
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.homeListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = OrchardChromeHeight),
        ) {
            // Masthead. Greets you, judges your 3am listening silently.
            item {
                GlassHomeHeader(auth = data.auth, onProfile = actions.openProfile)
            }

            // Spotify-style compact recents grid in FENORA glass.
            val recents = if (homeFilter == SoniqraHomeFilter.VIDEOS) emptyList() else (data.playlists + data.artists).filter { itemMatchesHomeFilter(it, homeFilter) }.take(8)
            if (recents.isNotEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        recents.chunked(2).forEach { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowItems.forEach { item ->
                                    Surface(
                                        color = Color.White.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).clickable { data.open(item) },
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            ArtworkTile(item.artworkUrl, item.title, Modifier.size(32.dp).clip(RoundedCornerShape(12.dp)), 12)
                                            Text(
                                                item.title,
                                                color = CanopyColors.Text,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }

            val visibleSpotlight = spotlight.filter { itemMatchesHomeFilter(it.item, homeFilter) }
            if (!offline && homeFilter == SoniqraHomeFilter.TODO && visibleSpotlight.isNotEmpty()) {
                item {
                    DiscoverCarousel(
                        title = "Tu descubrimiento diario",
                        entries = visibleSpotlight,
                        onPlayAll = { data.play(visibleSpotlight.first().item) },
                        onClick = { item ->
                            val mix = actions.startMix
                            if (item is CatalogItem.Song && mix != null) mix(item.track) else data.open(item)
                        },
                    )
                }
            }

            if (offline) {
                item {
                    OfflineModeBanner(downloadedTracks.size, data.loadError)
                    Spacer(Modifier.height(14.dp))
                }
            }

            if (homeFilter == SoniqraHomeFilter.MUSICA && data.quickPicks.isNotEmpty()) {
                homeQuickPicks(
                    data.quickPicks,
                    data.seeAll("Música para ti", data.quickPicks.map { CatalogItem.Song(it) }),
                    row = quickPickRow,
                )
            }
            if (homeFilter == SoniqraHomeFilter.PODCASTS && podcastSuggestions.isNotEmpty()) {
                homeRail(
                    "Podcasts para ti", podcastSuggestions, "pod",
                    data.seeAll("Podcasts para ti", podcastSuggestions),
                    subtitle = "Sugerencias reales", card = collectionCard,
                )
            }
            if (homeFilter == SoniqraHomeFilter.VIDEOS) {
                item {
                    SoniqraVideosSpace(
                        feed = videoFeed,
                        loading = videosLoading,
                        onSearch = actions.searchVideos,
                        onOpenChannel = actions.fetchChannelVideos,
                        onFetchAccount = actions.fetchVideoAccount,
                        onFetchSection = actions.fetchVideoSection,
                        onDownloadAudio = actions.downloadAudio,
                        onDownloadVideo = actions.downloadVideo,
                        onResolveVideo = actions.resolveVideoStream,
                onVideoSocial = actions.videoSocial,
                        onPauseMusic = actions.pauseMusic,
                    )
                }
            }
            if (homeFilter == SoniqraHomeFilter.DJ_IA) {
                val djTracks = data.quickPicks.ifEmpty { data.topSongs }
                item {
                    MessagePanel(
                        "DJ IA",
                        "Tu mezcla inteligente: elige una canción y SONIQRA sigue mezclando por ti, sin pausas feas.",
                        if (djTracks.isNotEmpty()) "Iniciar mezcla" else "Buscar música",
                        if (djTracks.isNotEmpty()) {
                            { (actions.startMix ?: actions.play)(djTracks.first()) }
                        } else actions.search,
                    )
                }
                if (djTracks.isNotEmpty()) {
                    homeQuickPicks(
                        djTracks,
                        data.seeAll("Mezcla DJ IA", djTracks.map { CatalogItem.Song(it) }),
                        row = quickPickRow,
                    )
                }
            }
            if (homeFilter == SoniqraHomeFilter.PODCASTS &&
                recents.isEmpty() && visibleSpotlight.isEmpty() &&
                data.sections.none { section -> section.items.any { isPodcastItem(it, section.title) } } &&
                data.playlists.none { isPodcastItem(it) } && podcastSuggestions.isEmpty()
            ) {
                item {
                    MessagePanel(
                        "Sin podcasts todavía",
                        "Aquí solo salen podcasts. Busca uno y guárdalo para verlo en esta vista.",
                        "Buscar podcasts",
                        actions.search,
                    )
                }
            }

            data.layout.forEach { config ->
                if (!config.enabled) return@forEach
                if (homeFilter == SoniqraHomeFilter.DJ_IA || homeFilter == SoniqraHomeFilter.VIDEOS) return@forEach
                if (homeFilter == SoniqraHomeFilter.PODCASTS &&
                    config.section != BuiltInHomeSection.YOUR_PLAYLISTS &&
                    config.section != BuiltInHomeSection.RECOMMENDATIONS
                ) return@forEach

                when (config.section) {
                    BuiltInHomeSection.YOUR_PLAYLISTS -> {
                        if (offline) return@forEach
                        val playlistItems = data.playlists.filter { itemMatchesHomeFilter(it, homeFilter) }
                        if (playlistItems.isNotEmpty()) {
                            val openAll = data.seeAll("Tus playlists", playlistItems)
                            homeRail(
                                "Tus playlists", playlistItems, "pl", openAll,
                                header = { AccountSectionTitle("Tus playlists", data.auth, openAll) },
                                card = collectionCard,
                            )
                        }
                    }
                    BuiltInHomeSection.SUBSCRIBED_ARTISTS -> {
                        if (offline) return@forEach
                        val artistItems = data.artists.filter { itemMatchesHomeFilter(it, homeFilter) }
                        if (artistItems.isNotEmpty()) {
                            homeRail(
                                "Sigue escuchando", artistItems, "art", data.seeAll("Sigue escuchando", artistItems),
                                subtitle = "Artistas que sigues", spacing = 16.dp, card = artistCard,
                            )
                        }
                    }
                    BuiltInHomeSection.TOP_SONGS -> {
                        if (offline) return@forEach
                        val picks = if (homeFilter == SoniqraHomeFilter.MUSICA || homeFilter == SoniqraHomeFilter.TODO) data.quickPicks else emptyList()
                        if (picks.size >= QUICK_PICKS_PER_PAGE) {
                            homeQuickPicks(
                                picks,
                                data.seeAll("Selecciones rápidas", picks.map { CatalogItem.Song(it) }),
                                row = quickPickRow,
                            )
                        }
                    }
                    BuiltInHomeSection.RECOMMENDATIONS -> {
                        if (offline) return@forEach
                        when (val state = data.state) {
                            is LoadState.Content -> {
                                state.value.forEach { section ->
                                    val sectionItems = section.items.filter {
                                        itemMatchesHomeFilter(it, homeFilter, section.title)
                                    }
                                    if (sectionItems.isEmpty()) return@forEach
                                    homeRail(
                                        section.title, sectionItems, section.id,
                                        data.seeAll(section.title, sectionItems, section.browseId, section.params),
                                        sectionKey = section.id,
                                        card = collectionCard,
                                    )
                                }
                            }
                            LoadState.Loading -> {
                                item { HomeSectionShimmer("Recomendaciones") }
                            }
                            is LoadState.Empty -> {
                                item {
                                    MessagePanel("Todo tranquilo", state.message, "Actualizar", actions.refresh)
                                }
                            }
                            else -> Unit
                        }
                    }
                    BuiltInHomeSection.DOWNLOADED_PLAYLISTS -> {
                        if (!offline) return@forEach
                        if (data.offlinePlaylists.isNotEmpty()) {
                            homeRail(
                                "Playlists descargadas", data.offlinePlaylists, "off_pl",
                                data.seeAll("Playlists descargadas", data.offlinePlaylists), card = collectionCard,
                            )
                        }
                    }
                    BuiltInHomeSection.DOWNLOADED_ARTISTS -> {
                        if (!offline) return@forEach
                        if (data.offlineArtists.isNotEmpty()) {
                            homeRail(
                                "Artistas descargados", data.offlineArtists, "off_art",
                                data.seeAll("Artistas descargados", data.offlineArtists), spacing = 16.dp, card = artistCard,
                            )
                        }
                    }
                    BuiltInHomeSection.DOWNLOADED_ALBUMS -> {
                        if (!offline) return@forEach
                        if (data.offlineAlbums.isNotEmpty()) {
                            homeRail(
                                "Álbumes descargados", data.offlineAlbums, "off_alb",
                                data.seeAll("Álbumes descargados", data.offlineAlbums),
                                card = collectionCard,
                            )
                        }
                    }
                    BuiltInHomeSection.DOWNLOADED_SONGS -> {
                        if (!offline) return@forEach
                        if (downloadedTracks.isNotEmpty()) {
                            homeTrackSection(
                                "Canciones descargadas", downloadedTracks, "off_trk",
                                data.seeAll("Canciones descargadas", downloadedTracks.map { CatalogItem.Song(it) }),
                                row = rankedRow,
                            )
                        } else {
                            item {
                                MessagePanel(
                                    title = "Sin música descargada",
                                    message = if (data.loadError != null) {
                                        "Inicio no pudo cargar. Inténtalo otra vez o descarga canciones para escuchar sin internet."
                                    } else {
                                        "Estás sin internet. Conéctate para escuchar música o descarga canciones para oírlas sin conexión."
                                    },
                                    actionLabel = if (data.loadError != null) "Intentar otra vez" else "Reconectar",
                                    onAction = actions.refresh,
                                )
                            }
                        }
                    }
                }
            }

            if (homeFilter != SoniqraHomeFilter.VIDEOS) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        TextButton(onClick = actions.editLayout) {
                            Text("Editar inicio", color = CanopyColors.Muted)
                        }
                    }
                }
            }
        }
        StatusBarScrim()
    }
}

/** Fades rails out under the status bar so the clock stays legible. */
@Composable
private fun StatusBarScrim() {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        Modifier
            .fillMaxWidth()
            .height(top + 24.dp)
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.6f),
                    0.5f to Color.Black.copy(alpha = 0.35f),
                    1f to Color.Transparent,
                )
            )
    )
}

internal fun catalogItemBadge(item: CatalogItem): String =
    when (item) {
        is CatalogItem.Song -> "CANCIÓN"
        is CatalogItem.Record -> "ÁLBUM"
        is CatalogItem.Performer -> "ARTISTA"
        is CatalogItem.Collection -> {
            if (item.playlist.title.contains("mix", ignoreCase = true) ||
                item.playlist.title.contains("radio", ignoreCase = true)
            ) {
                "MIX"
            } else {
                "PLAYLIST"
            }
        }
        is CatalogItem.Category -> "CATEGORÍA"
    }

internal fun catalogSubtitle(item: CatalogItem): String =
    when (item) {
        is CatalogItem.Song -> item.track.artist
        is CatalogItem.Record -> item.album.artist
        is CatalogItem.Performer -> item.artist.subtitle.ifBlank { "Artista" }
        is CatalogItem.Collection -> item.playlist.author.ifBlank { "Playlist" }
        is CatalogItem.Category -> ""
    }

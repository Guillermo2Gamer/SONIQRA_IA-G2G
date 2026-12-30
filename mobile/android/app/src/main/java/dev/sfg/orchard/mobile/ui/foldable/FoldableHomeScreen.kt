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


package dev.sfg.orchard.mobile.ui.foldable

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.sfg.orchard.mobile.model.BuiltInHomeSection
import dev.sfg.orchard.mobile.model.CatalogItem
import dev.sfg.orchard.mobile.model.LoadState
import dev.sfg.orchard.mobile.ui.components.HomeSectionShimmer
import dev.sfg.orchard.mobile.ui.screens.HomeData
import dev.sfg.orchard.mobile.ui.screens.VideoFeed
import dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter
import dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilterState
import dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive
import dev.sfg.orchard.mobile.ui.screens.isPodcastItem
import dev.sfg.orchard.mobile.ui.screens.itemMatchesHomeFilter
import dev.sfg.orchard.mobile.ui.screens.HomeSectionSheet
import dev.sfg.orchard.mobile.ui.scroll.OrchardLazyColumn as LazyColumn

internal fun catalogItemSubtitle(item: CatalogItem): String =
    when (item) {
        is CatalogItem.Song -> item.track.artist
        is CatalogItem.Collection -> item.playlist.author
        is CatalogItem.Record -> item.album.artist
        is CatalogItem.Performer -> item.artist.subtitle
        is CatalogItem.Category -> item.title
    }

private const val MAX_PICKS = 6

private fun isLikedMusic(item: CatalogItem): Boolean =
    item is CatalogItem.Collection && item.playlist.id.removePrefix("VL") == "LM"

/** First album or playlist of each shelf; library playlists fill in when the shelves run short. */
private fun topPicks(data: HomeData): List<TopPick> {
    fun lead(items: List<CatalogItem>) =
        items.firstOrNull {
            (it is CatalogItem.Record || it is CatalogItem.Collection) && it.artworkUrl.isNotBlank() && !isLikedMusic(it)
        }
    val picks = data.sections.mapNotNull { section -> lead(section.items)?.let { TopPick(section.title, it) } }
    val library = data.playlists.filter { it.artworkUrl.isNotBlank() && !isLikedMusic(it) }.map { TopPick("Tus playlists", it) }
    return (picks + library).distinctBy { it.item.stableId }.take(MAX_PICKS)
}

// Foldable and tablet Home: title, Top Picks, then shelves laid out by content type.
@Composable
fun FoldableHomeScreen(data: HomeData) {
    HomeSectionSheet(data)

    val actions = data.actions
    val offline = data.offline
    val openCatalogItem: (CatalogItem) -> Unit = data::open
    val homeFilter = SoniqraHomeFilterState.current
    val picks = remember(data.sections, data.playlists, homeFilter) {
        topPicks(data).filter { itemMatchesHomeFilter(it.item, homeFilter) }
    }
    // Feed lives in shared state: rotating swaps this composition for
    // the other orientation's, and the page must not reload from zero.
    var videoFeed by dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.feed
    var videosLoading by dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.feedLoading
    LaunchedEffect(homeFilter) {
        if (homeFilter == SoniqraHomeFilter.VIDEOS && !dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.feedLoaded.value && videoFeed.home.isEmpty() && videoFeed.subscriptions.isEmpty()) {
            videosLoading = true
            videoFeed = actions.fetchVideos?.invoke() ?: VideoFeed()
            dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.feedLoaded.value =
                videoFeed.home.isNotEmpty() || videoFeed.subscriptions.isNotEmpty()
            videosLoading = false
        }
    }

    // Shorts immersive in landscape too: no header, feed fills the area
    // beside the sidebar, mini player hidden by the sidebar chrome.
    if (soniqraShortsImmersive()) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            dev.sfg.orchard.mobile.ui.screens.SoniqraVideosSpace(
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

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val available = maxWidth
        LazyColumn(
            state = dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.homeListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = FoldableChromeHeight),
        ) {
            item { FoldableHomeHeader(auth = data.auth, onProfile = actions.openProfile) }

            if (homeFilter == SoniqraHomeFilter.VIDEOS) {
                item {
                    dev.sfg.orchard.mobile.ui.screens.SoniqraVideosSpace(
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

            if (!offline && homeFilter != SoniqraHomeFilter.VIDEOS && picks.size >= 2) {
                item {
                    FoldableTopPicks(picks, available, openCatalogItem)
                    Spacer(Modifier.height(36.dp))
                }
            }

            if (offline) {
                item {
                    FoldableOfflineBanner(data.downloadedTracks.size, data.loadError)
                    Spacer(Modifier.height(16.dp))
                }
            }

            if (data.state is LoadState.Loading) {
                item { HomeSectionShimmer(title = "Cargando...") }
            }

            if (homeFilter == SoniqraHomeFilter.DJ_IA) {
                val djSongs = data.topSongs.map { CatalogItem.Song(it) }
                if (djSongs.isNotEmpty()) {
                    foldableSongShelf("DJ IA · Mezcla para ti", djSongs, available, data.seeAll("DJ IA", djSongs), openCatalogItem)
                }
            }
            if (homeFilter == SoniqraHomeFilter.PODCASTS &&
                data.sections.none { section -> section.items.any { isPodcastItem(it, section.title) } } &&
                data.playlists.none { isPodcastItem(it) }
            ) {
                item {
                    dev.sfg.orchard.mobile.ui.components.MessagePanel(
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
                        val items = data.playlists.filter { it.playlist.trackCount != 0 && itemMatchesHomeFilter(it, homeFilter) }
                        if (items.isNotEmpty()) {
                            foldableRail("Tus playlists", items, data.seeAll("Tus playlists", items), openCatalogItem)
                        }
                    }

                    BuiltInHomeSection.SUBSCRIBED_ARTISTS -> {
                        if (offline) return@forEach
                        val items = data.artists.filter { itemMatchesHomeFilter(it, homeFilter) }
                        if (items.isNotEmpty()) {
                            foldableRail("Sigue escuchando", items, data.seeAll("Sigue escuchando", items), openCatalogItem)
                        }
                    }

                    BuiltInHomeSection.TOP_SONGS -> {
                        if (offline) return@forEach
                        val items = data.topSongs.map { CatalogItem.Song(it) }
                        if (items.isNotEmpty()) {
                            foldableSongShelf("Canciones top", items, available, data.seeAll("Canciones top", items), openCatalogItem)
                        }
                    }

                    BuiltInHomeSection.RECOMMENDATIONS -> {
                        if (offline) return@forEach
                        data.sections.forEach { section ->
                            val sectionItems = section.items.filter {
                                itemMatchesHomeFilter(it, homeFilter, section.title)
                            }
                            if (sectionItems.isEmpty()) return@forEach
                            val seeAll = data.seeAll(section.title, sectionItems, section.browseId, section.params)
                            val songs = sectionItems.filterIsInstance<CatalogItem.Song>()
                            if (songs.size == sectionItems.size) {
                                foldableSongShelf(section.title, songs, available, seeAll, openCatalogItem, sectionKey = section.id)
                            } else {
                                foldableRail(section.title, sectionItems, seeAll, openCatalogItem, sectionKey = section.id)
                            }
                        }
                    }

                    BuiltInHomeSection.DOWNLOADED_PLAYLISTS -> {
                        val items = data.offlinePlaylists
                        if (items.isNotEmpty()) {
                            foldableRail("Playlists descargadas", items, data.seeAll("Playlists descargadas", items), openCatalogItem)
                        }
                    }

                    BuiltInHomeSection.DOWNLOADED_ARTISTS -> {
                        val items = data.offlineArtists
                        if (items.isNotEmpty()) {
                            foldableRail("Artistas descargados", items, data.seeAll("Artistas descargados", items), openCatalogItem)
                        }
                    }

                    BuiltInHomeSection.DOWNLOADED_ALBUMS -> {
                        val items = data.offlineAlbums
                        if (items.isNotEmpty()) {
                            foldableRail("Álbumes descargados", items, data.seeAll("Álbumes descargados", items), openCatalogItem)
                        }
                    }

                    BuiltInHomeSection.DOWNLOADED_SONGS -> {
                        if (data.downloadedTracks.isNotEmpty()) {
                            val items = data.downloadedTracks.map { CatalogItem.Song(it) }
                            foldableSongShelf("Canciones descargadas", items, available, data.seeAll("Canciones descargadas", items), openCatalogItem)
                        }
                    }
                }
            }
        }
    }
}

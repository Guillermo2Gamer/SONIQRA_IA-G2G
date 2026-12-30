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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.sfg.orchard.mobile.auth.AuthState
import dev.sfg.orchard.mobile.download.DownloadItem
import dev.sfg.orchard.mobile.download.DownloadStatus
import dev.sfg.orchard.mobile.model.CatalogItem
import dev.sfg.orchard.mobile.model.CatalogSection
import dev.sfg.orchard.mobile.model.HomeSectionConfig
import dev.sfg.orchard.mobile.model.LibrarySnapshot
import dev.sfg.orchard.mobile.model.LoadState
import dev.sfg.orchard.mobile.model.OrchardSettings
import dev.sfg.orchard.mobile.model.Track
import dev.sfg.orchard.mobile.ui.components.CatalogSectionBottomSheet

class HomeActions(
    val refresh: () -> Unit,
    val search: () -> Unit,
    val play: (Track) -> Unit,
    val openDetail: (String) -> Unit,
    val editLayout: () -> Unit,
    val toggleLike: (Track) -> Unit,
    val playNext: ((Track) -> Unit)?,
    val addToQueue: ((Track) -> Unit)?,
    val addToPlaylist: ((Track) -> Unit)?,
    val share: ((Track) -> Unit)?,
    val openProfile: () -> Unit,
    val fetchSectionItems: (suspend (String, String) -> List<CatalogItem>)?,
    val playItem: ((CatalogItem) -> Unit)?,
    val playCollection: ((String, String) -> Unit)?,
    /** Plays the song over a queue of its radio. */
    val startMix: ((Track) -> Unit)? = null,
    val fetchPodcasts: (suspend () -> List<CatalogItem>)? = null,
    val fetchVideos: (suspend () -> VideoFeed)? = null,
    val searchVideos: (suspend (String) -> VideoSearch)? = null,
    /** Opens a YouTube channel by id: (channelId, channelName) -> its videos. */
    val fetchChannelVideos: (suspend (String, String) -> List<CatalogItem>)? = null,
    /** Signed-in YouTube account header for the Cuenta section. */
    val fetchVideoAccount: (suspend () -> VideoAccount?)? = null,
    /** YouTube sections by kind: "history", "liked", "watchLater", "shorts". */
    val fetchVideoSection: (suspend (String) -> List<CatalogItem>)? = null,
    val downloadAudio: ((Track, dev.sfg.orchard.mobile.model.AudioQuality) -> Unit)? = null,
    val downloadVideo: ((Track, Int) -> Unit)? = null,
    /** Native video stream candidates for the YouTube space player. */
    val resolveVideoStream: (suspend (String) -> List<dev.sfg.orchard.mobile.playback.VideoStreams>)? = null,
    /** Like/comments for YouTube videos and Shorts. */
    val videoSocial: VideoSocialActions? = null,
    val pauseMusic: (() -> Unit)? = null,
)

/** Normal-YouTube feed: the account's subscriptions first, then home suggestions. */
data class VideoFeed(
    val subscriptions: List<CatalogItem> = emptyList(),
    val home: List<CatalogItem> = emptyList(),
)

data class VideoSearch(
    val channels: List<CatalogItem> = emptyList(),
    val videos: List<CatalogItem> = emptyList(),
)

/** Signed-in normal-YouTube account, as far as the session reports it. */
data class VideoAccount(
    val name: String = "",
    val handle: String = "",
    val avatarUrl: String = "",
    val channelId: String = "",
)

data class HomeSectionSheetState(
    val title: String,
    val initialItems: List<CatalogItem>,
    val browseId: String = "",
    val params: String = "",
)

/** Inputs, derived rails and actions shared by the phone and foldable Home layouts. */
@Stable
class HomeData internal constructor(
    settings: OrchardSettings,
    state: LoadState<List<CatalogSection>>,
    library: LibrarySnapshot,
    auth: AuthState,
    downloads: List<DownloadItem>,
    downloadedTrackIds: Set<String>,
    isOffline: Boolean,
    actions: HomeActions,
) {
    // Collections compare by reference; structural equals on every recomposition is costly.
    // Rails below are getters: they read these States directly, so they never go stale.
    var settings by mutableStateOf(settings, referentialEqualityPolicy()); internal set
    var state by mutableStateOf(state, referentialEqualityPolicy()); internal set
    var library by mutableStateOf(library, referentialEqualityPolicy()); internal set
    var auth by mutableStateOf(auth); internal set
    internal var downloads by mutableStateOf(downloads, referentialEqualityPolicy())
    var downloadedTrackIds by mutableStateOf(downloadedTrackIds, referentialEqualityPolicy()); internal set
    var isOffline by mutableStateOf(isOffline); internal set
    var actions by mutableStateOf(actions, referentialEqualityPolicy()); internal set

    /** Rail whose "See all" sheet is open. */
    var sheet by mutableStateOf<HomeSectionSheetState?>(null)

    val offline get() = isOffline || state is LoadState.Error

    /** Why Home fell back to downloads while the network is up; null when it is really offline. */
    val loadError: String? get() = if (isOffline) null else (state as? LoadState.Error)?.message
    val layout: List<HomeSectionConfig>
        get() = if (offline) settings.homeLayoutOffline else settings.homeLayoutOnline
    val sections get() = (state as? LoadState.Content)?.value.orEmpty()

    val downloadedTracks get() = run {
        downloads.filter { it.status == DownloadStatus.COMPLETED && it.filePath.isNotBlank() }.map { it.track }
    }
    private var likedFor: LibrarySnapshot? = null
    private var likedCache: Set<String> = emptySet()
    // Rows ask once each, so the set is rebuilt only when the library changes.
    private val likedIds: Set<String>
        get() = library.let { current ->
            if (current !== likedFor) {
                likedCache = current.likedTracks.mapTo(HashSet()) { it.id }
                likedFor = current
            }
            likedCache
        }

    val playlists get() = run {
        library.savedPlaylists.map { CatalogItem.Collection(it) }
            .ifEmpty { itemsOfKind<CatalogItem.Collection>() }
            .distinctBy { it.stableId }
    }
    val artists get() = run {
        library.savedArtists.map { CatalogItem.Performer(it) }
            .ifEmpty { itemsOfKind<CatalogItem.Performer>() }
            .distinctBy { it.stableId }
    }
    val topSongs get() = run {
        library.mostPlayed
            .ifEmpty { library.likedTracks }
            .ifEmpty { library.recentlyPlayed }
            .ifEmpty { itemsOfKind<CatalogItem.Song>().map { it.track } }
            .distinctBy { it.id }
    }

    val offlinePlaylists get() = run {
        offlinePlaylistItems(downloadedTracks, downloadedTrackIds, library.savedPlaylists)
    }
    val offlineArtists get() = offlineArtistItems(downloadedTracks, library.savedArtists)
    val offlineAlbums get() = offlineAlbumItems(downloadedTracks)

    internal val spotlight get() = discoverEntries(state, library, java.time.LocalDate.now().toEpochDay())
    internal val quickPicks get() = quickPickTracks(library, sections, java.time.LocalDate.now().toEpochDay())
    /** Artwork-bearing catalog items first, then saved playlists, albums and likes. */
    val heroItems get() = run {
        (
            sections.flatMap { it.items }.filter { it.artworkUrl.isNotBlank() } +
                library.savedPlaylists.map { CatalogItem.Collection(it) } +
                library.savedAlbums.map { CatalogItem.Record(it) } +
                library.likedTracks.map { CatalogItem.Song(it) }
            ).distinctBy { it.stableId }.take(6)
    }

    fun isLiked(track: Track): Boolean = track.id in likedIds

    fun open(item: CatalogItem) {
        when (item) {
            is CatalogItem.Song -> actions.play(item.track)
            else -> actions.openDetail(item.stableId)
        }
    }

    fun play(item: CatalogItem) {
        val actions = actions
        actions.playItem?.let { return it(item) }
        val playCollection = actions.playCollection ?: return open(item)
        when (item) {
            is CatalogItem.Song -> actions.play(item.track)
            is CatalogItem.Collection -> playCollection(item.playlist.id, item.title)
            is CatalogItem.Record -> playCollection(item.album.id, item.title)
            is CatalogItem.Performer -> playCollection(item.artist.id, item.title)
            is CatalogItem.Category -> actions.openDetail(item.stableId)
        }
    }

    fun seeAll(title: String, items: List<CatalogItem>, browseId: String = "", params: String = ""): () -> Unit =
        { sheet = HomeSectionSheetState(title, items, browseId, params) }

    private inline fun <reified T : CatalogItem> itemsOfKind(): List<T> =
        sections.flatMap { it.items }.filterIsInstance<T>()
}

@Composable
fun rememberHomeData(
    settings: OrchardSettings,
    state: LoadState<List<CatalogSection>>,
    library: LibrarySnapshot,
    auth: AuthState,
    downloads: List<DownloadItem>,
    downloadedTrackIds: Set<String>,
    isOffline: Boolean,
    actions: HomeActions,
): HomeData =
    remember { HomeData(settings, state, library, auth, downloads, downloadedTrackIds, isOffline, actions) }.apply {
        this.settings = settings
        this.state = state
        this.library = library
        this.auth = auth
        this.downloads = downloads
        this.downloadedTrackIds = downloadedTrackIds
        this.isOffline = isOffline
        this.actions = actions
    }

/** "See all" sheet for the rail named by [HomeData.sheet]. */
@Composable
internal fun HomeSectionSheet(data: HomeData) {
    val sheet = data.sheet ?: return
    CatalogSectionBottomSheet(
        title = sheet.title,
        initialItems = sheet.initialItems,
        browseId = sheet.browseId,
        params = sheet.params,
        onFetchFullItems = data.actions.fetchSectionItems,
        onPlay = data.actions.play,
        onPlayItem = data::play,
        onOpen = data.actions.openDetail,
        onDismiss = { data.sheet = null },
    )
}

/** Title and detail line of the banner over Home's downloads-only fallback. */
internal fun offlineBannerText(downloadedCount: Int, loadError: String?): Pair<String, String> {
    if (loadError != null) return "Inicio no pudo cargar" to loadError.ifBlank { "Algo salió mal. Desliza hacia abajo para intentarlo otra vez." }
    val detail = if (downloadedCount > 0) "Mostrando música descargada ($downloadedCount ${if (downloadedCount == 1) "canción" else "canciones"})"
    else "Sin conexión a internet"
    return "Modo sin conexión" to detail
}

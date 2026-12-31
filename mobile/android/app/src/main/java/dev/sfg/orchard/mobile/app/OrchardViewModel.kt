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

package dev.sfg.orchard.mobile.app

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.sfg.orchard.mobile.MobileUpdateMetadata
import dev.sfg.orchard.mobile.OrchardGraph
import dev.sfg.orchard.mobile.UpdateState
import dev.sfg.orchard.mobile.artwork.ArtistImages
import dev.sfg.orchard.mobile.artwork.TrackArtwork
import dev.sfg.orchard.mobile.audio.selfDeviceLabel
import dev.sfg.orchard.mobile.auth.AuthState
import dev.sfg.orchard.mobile.connect.ConnectState
import dev.sfg.orchard.mobile.discord.DiscordPresenceStatus
import dev.sfg.orchard.mobile.download.DownloadItem
import dev.sfg.orchard.mobile.lastfm.LastfmState
import dev.sfg.orchard.mobile.listenbrainz.ListenBrainzState
import dev.sfg.orchard.mobile.local.toPlaylist
import dev.sfg.orchard.mobile.library.AppleLibraryRepository
import dev.sfg.orchard.mobile.library.withHistory
import dev.sfg.orchard.mobile.model.BrowseDetail
import dev.sfg.orchard.mobile.model.AudioQuality
import dev.sfg.orchard.mobile.model.*
import dev.sfg.orchard.mobile.playback.ListeningPartyManager
import dev.sfg.orchard.mobile.playback.LocalPlaybackController
import dev.sfg.orchard.mobile.qobuz.QobuzQuality
import dev.sfg.orchard.mobile.qobuz.QobuzStatus
import dev.sfg.orchard.mobile.social.PartyState
import dev.sfg.orchard.mobile.songlinks.LinkResolution
import dev.sfg.orchard.mobile.songlinks.SongLinksCoordinator
import dev.sfg.orchard.mobile.songlinks.SongShareState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Presentation state holder for the standalone shell and both playback targets. */
class OrchardViewModel(application: Application) : AndroidViewModel(application) {
    private val graph = OrchardGraph.from(application)
    private val songLinksCoordinator = SongLinksCoordinator(graph.songLinks)
    val shareState: StateFlow<SongShareState?> = songLinksCoordinator.shareState
    private val local = LocalPlaybackController(application, viewModelScope)
    val videoPlayer: StateFlow<androidx.media3.common.Player?> = local.player
    private val nowPlaying = NowPlayingMetadata(graph, viewModelScope, local)
    val musicVideo: StateFlow<MusicVideoState> =
        combine(nowPlaying.musicVideo, graph.streams.videoQuality, graph.settings.settings) { state, quality, settings ->
            val current = quality?.takeIf { it.videoId == state.videoId }
            state.copy(height = current?.height ?: 0, heights = current?.heights.orEmpty(), maxHeight = settings.videoMaxHeight)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, MusicVideoState())

    /**
     * Scoped here rather than on the graph: it drives [LocalPlaybackController], which is created
     * and closed with this view model, so a longer-lived party would outlive the player it commands.
     */
    private val party = ListeningPartyManager(
        context = application,
        http = graph.http,
        scope = viewModelScope,
        player = local,
        displayName = Build.MODEL.takeIf(String::isNotBlank) ?: application.selfDeviceLabel(),
    )
    val listeningParty: StateFlow<PartyState> = party.state
    private val playbackTargets = PlaybackTargets(application, graph, viewModelScope, party)
    val targets: StateFlow<PlaybackTargetState> = playbackTargets.state
    private val targetPlayback: StateFlow<PlaybackSnapshot> = combine(
        local.snapshot,
        graph.connect.remotePlayback,
        targets,
    ) { localSnapshot, remoteSnapshot, targetState ->
        when (targetState.selected) {
            PlaybackTarget.LocalPhone -> localSnapshot
            is PlaybackTarget.Remote -> remoteSnapshot
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackSnapshot())
    val playback: StateFlow<PlaybackSnapshot> = combine(
        targetPlayback,
        nowPlaying.artwork,
        nowPlaying.upcomingArtwork,
        nowPlaying.artistCredits,
    ) { snapshot, artwork, upcoming, artistCredits ->
        val track = snapshot.currentTrack
        if (track == null) return@combine snapshot
        // At a handoff the prefetched art already matches while the current lookup restarts.
        val matchingArtwork = listOfNotNull(artwork, upcoming).filter { it.trackId == track.id }
            .maxByOrNull { if (it.preferredVideoUrl.isNotBlank()) 1 else 0 }
        val matchingArtists = artistCredits?.takeIf { it.first == track.id }?.second.orEmpty()
        snapshot.copy(
            currentTrack = track.withArtwork(matchingArtwork).copy(artists = matchingArtists.ifEmpty { track.artists }),
            // A mix presents the next song from the queue before it is current.
            queue = snapshot.queue.withArtwork(upcoming?.takeIf { it.trackId != track.id }),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackSnapshot())
    /** [playback] minus its clock: emits on track, queue or transport changes, never on a tick. */
    val playbackState: StateFlow<PlaybackSnapshot> = playback.map { it.withoutClock() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackSnapshot())
    /** Stamped only when the values move, so the projection anchor is the real sample time. */
    val playbackClock: StateFlow<PlaybackClock> = playback.map { it.clock(0) }.distinctUntilChanged()
        .map { it.copy(sampledAtMs = android.os.SystemClock.elapsedRealtime()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackClock())

    private val homeFeed = HomeController(graph, viewModelScope) { showWarning(it) }
    val home: StateFlow<LoadState<List<CatalogSection>>> = homeFeed.home
    private val details = DetailController(graph, viewModelScope) { showWarning(it) }
    private val searcher = SearchController(graph, viewModelScope, songLinksCoordinator, ::openDetail)
    val query: StateFlow<String> = searcher.query
    val search: StateFlow<LoadState<SearchResults>> = searcher.results
    val detail: StateFlow<LoadState<BrowseDetail>> = details.detail
    val detailRefreshing: StateFlow<Boolean> = details.refreshing
    val detailArtwork: StateFlow<TrackArtwork?> = details.artwork
    val artistImages: StateFlow<ArtistImages?> = details.artistImages
    /**
     * Apple Music's library while it is the music source, with Orchard's Apple plays ahead of Apple's
     * history. The YouTube Music library never stands in for it, and nothing shows until the stored
     * source is known.
     */
    val library: StateFlow<LibrarySnapshot> =
        combine(
            graph.library.library,
            graph.appleLibrary.library,
            graph.settings.loadedSettings.map<OrchardSettings, Boolean?> { it.homeSource == APPLE_MUSIC_SOURCE }.onStart { emit(null) },
        ) { own, apple, appleSource ->
            when (appleSource) {
                null -> LibrarySnapshot()
                true -> (apple ?: LibrarySnapshot()).withHistory(own)
                false -> own
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySnapshot())
    /** Songs and playlists kept on this phone, and the one place that edits them. */
    val localLibrary = graph.localLibrary
    val localSnapshot: StateFlow<dev.sfg.orchard.mobile.local.LocalSnapshot> = graph.localLibrary.library
    private val mutableLibraryFilter = MutableStateFlow(LibraryFilter.PLAYLISTS)
    val libraryFilter: StateFlow<LibraryFilter> = mutableLibraryFilter.asStateFlow()
    val settings: StateFlow<OrchardSettings> = graph.settings.settings
    val searchHistory: StateFlow<List<String>> = graph.settings.searchHistory
    val auth: StateFlow<AuthState> = graph.auth.state
    val connect: StateFlow<ConnectState> = graph.connect.state
    val connectRemoteVolume: StateFlow<Float> = graph.connect.remote.map { it.volume }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 1f)
    val lyrics: StateFlow<LoadState<List<LyricLine>>> = nowPlaying.lyrics
    val discordStatus: StateFlow<DiscordPresenceStatus> = graph.discordPresence.status
    val qobuzStatus: StateFlow<QobuzStatus> = graph.qobuz.status
    val activeTrackIsQobuz: StateFlow<Boolean> = graph.activeTrackIsQobuz.asStateFlow()
    val activeStreamDetail: StateFlow<dev.sfg.orchard.mobile.model.StreamDetail> = graph.activeStreamDetail.asStateFlow()

    fun connectQobuz(token: String, userId: Long, appId: String, appSecret: String) =
        graph.qobuz.connect(token, userId, appId, appSecret)
    val maxActive: StateFlow<Boolean> = graph.maxActive

    fun disconnectQobuz() {
        graph.qobuz.disconnect()
        // MAX needs a subscription; fall back to High rather than leave a dead choice selected.
        val current = graph.settings.settings.value
        if (current.audioQuality == AudioQuality.MAX || current.cellularAudioQuality == AudioQuality.MAX) {
            graph.settings.updateSettings(
                current.copy(
                    audioQuality = current.audioQuality.takeUnless { it == AudioQuality.MAX } ?: AudioQuality.HIGH,
                    cellularAudioQuality = current.cellularAudioQuality.takeUnless { it == AudioQuality.MAX } ?: AudioQuality.HIGH,
                ),
            )
        }
    }
    suspend fun qobuzAlbumQuality(detail: BrowseDetail) = graph.qobuzResolver.albumQuality(detail)
    fun setQobuzEnabled(enabled: Boolean) = graph.qobuz.setEnabled(enabled)
    fun setQobuzQuality(quality: QobuzQuality) = graph.qobuz.setQuality(quality)

    val lastfmState: StateFlow<LastfmState> = graph.lastfm.state
    val listenBrainzState: StateFlow<ListenBrainzState> = graph.listenBrainz.state

    val activeBitrate: StateFlow<Int> = graph.activeBitrate.asStateFlow()
    val isOnline: StateFlow<Boolean> = graph.networkMonitor.isOnline
    val isNetworkMetered: StateFlow<Boolean> = graph.networkMonitor.isMetered
    val downloads: StateFlow<Map<String, DownloadItem>> = graph.downloads.downloads
    /** Video file downloads (picture + soundtrack) with live progress for the Downloads screen. */
    private val mutableVideoDownloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val videoDownloads: StateFlow<List<DownloadItem>> = mutableVideoDownloads
    val downloadedTrackIds: StateFlow<Set<String>> = graph.downloads.downloadedTrackIds
    val downloadingTrackIds: StateFlow<Set<String>> = graph.downloads.downloadingTrackIds
    val totalBytesUsed: StateFlow<Long> = graph.downloads.totalBytesUsedFlow

    fun downloadTrack(track: Track) = graph.downloads.downloadTrack(track)
    fun downloadTracks(tracks: List<Track>) = graph.downloads.downloadTracks(tracks)
    fun removeDownload(videoId: String) = graph.downloads.removeDownload(videoId)
    fun removeAllDownloads() = graph.downloads.removeAllDownloads()
    fun removeDownloads(tracks: List<Track>) = graph.downloads.removeDownloads(tracks.map { it.id })

    /** Playlists a song may join: local songs go to local playlists, online songs to saved ones. */
    fun playlistChoices(track: Track, saved: List<Playlist>): List<Playlist> = when {
        track.isLocal -> localSnapshot.value.let { snapshot -> snapshot.playlists.map { it.toPlaylist(snapshot) } }
        graph.appleLibrary.active -> saved.filter(AppleLibraryRepository::canAddTo)
        else -> saved
    }

    fun createPlaylist(title: String, track: Track?, onCreated: (String) -> Unit = {}) =
        details.createPlaylist(title, track, onCreated)
    fun addTrackToPlaylist(playlistId: String, track: Track) = details.addTrackToPlaylist(playlistId, track)
    fun removeTrackFromPlaylist(playlistId: String, track: Track) = details.removeTrackFromPlaylist(playlistId, track)
    fun deletePlaylist(playlistId: String) = details.deletePlaylist(playlistId)

    // Menu entry points. The picker UI supplies the target playlist through the public methods above.
    fun addTrackToPlaylistMenu(track: Track) = graph.postWarning("Choose a playlist to add ${track.title} to.")
    fun removeTrackFromCurrentPlaylist(track: Track) {
        val id = details.activeId
        if (id.isNotBlank()) removeTrackFromPlaylist(id, track)
    }
    fun moveTrackInCurrentPlaylist(fromIndex: Int, toIndex: Int) = details.moveTrackInActivePlaylist(fromIndex, toIndex)

    private val stationQueue = MutableStateFlow<StationQueue?>(null)
    private val autoplay = AutoplayController(graph, viewModelScope, local, playback, targets, stationQueue)
    val autoplayLoading: StateFlow<Boolean> = autoplay.loading
    val autoplayError: StateFlow<String> = autoplay.error

    private val nonMusicSkipper = NonMusicSkipper(graph, viewModelScope, local, playback, targets, party.state)
    /** The non-music span to offer a Skip button for right now, or null. */
    val nonMusicSegment: StateFlow<dev.sfg.orchard.mobile.model.NonMusicSegment?> = nonMusicSkipper.offered
    fun skipNonMusic() = nonMusicSkipper.skip()

    private val warnings = WarningBanner(viewModelScope)
    val warning: StateFlow<String> = warnings.message

    private val transport = Transport(graph, viewModelScope, local, party, playback, targets, musicVideo) { showWarning(it) }
    internal val sourceSwitch = SourceSwitchReset(graph, viewModelScope, local, targets)
    private val sleepTimer = SleepTimer(viewModelScope, playback) {
        transport.remoteOrLocal({ graph.connect.command("pause") }, local::pause)
    }
    val sleepTimerRemainingSeconds: StateFlow<Long> = sleepTimer.remainingSeconds
    val sleepTimerEndOfTrack: StateFlow<Boolean> = sleepTimer.endOfTrack

    private val launcher = QueueLauncher(
        graph, viewModelScope, local, playback, targets, BestMixPreparer(graph, application.cacheDir),
        showWarning = { showWarning(it) }, openDetail = ::openDetail, station = stationQueue,
    )
    private val accountLinks = AccountLinks(graph, viewModelScope) { showWarning(it) }

    val updateState: StateFlow<UpdateState> = graph.updates.state
    val releaseNotes = graph.releaseNotes

    private val cache = CacheSizeTracker(application, graph, viewModelScope)
    val cacheSizeBytes: StateFlow<Long> = cache.sizeBytes
    val isClearingCache: StateFlow<Boolean> = cache.clearing

    fun checkForUpdates() = graph.updates.checkForUpdates()
    fun installUpdate(metadata: MobileUpdateMetadata) = graph.updates.downloadAndInstallUpdate(metadata)
    fun dismissUpdate() = graph.updates.dismiss()

    init {
        refreshHome()
        refreshCacheSize()
        homeFeed.observe()
        searcher.observe()
        playbackTargets.observe()
        nowPlaying.observeArtwork(targetPlayback)
        nowPlaying.observeArtistCredits(targetPlayback)
        details.observeArtwork()
        nowPlaying.observeLyrics(playback)
        observeAuthentication()
        viewModelScope.launch {
            graph.settings.loadedSettings.map { it.youtubeLanguage }.distinctUntilChanged().drop(1).collectLatest {
                if (graph.auth.session() != null) graph.library.refreshSignedInLibrary()
            }
        }
        observeDiscordPresence()
        observeWarnings()
        nowPlaying.observeMusicVideo(targets)
        autoplay.observe()
        nonMusicSkipper.observe()
        sourceSwitch.observe()
    }

    fun refreshHome() {
        homeFeed.refresh()
        graph.appleLibrary.refresh()
    }

    fun updateQuery(value: String) = searcher.update(value)
    fun runSearch(value: String = query.value) = searcher.run(value)
    fun clearSearchHistory() = graph.settings.clearSearchHistory()
    fun removeSearchHistoryItem(query: String) = graph.settings.removeSearchHistoryItem(query)
    fun selectLibraryFilter(filter: LibraryFilter) { mutableLibraryFilter.value = filter }

    fun openDetail(id: String) = details.load(id, detailSeed(id), preserveContent = false)

    fun refreshDetail() {
        val id = details.activeId
        if (id.isNotBlank()) details.load(id, detailSeed(id), preserveContent = true)
    }

    private fun detailSeed(id: String) = findCatalogItem(id, home.value, search.value, library.value, detail.value)
        ?: artistFromTracks(id, sequence {
            playback.value.currentTrack?.let { yield(it) }
            yieldAll(playback.value.queue)
            (detail.value as? LoadState.Content)?.value?.tracks?.let { yieldAll(it) }
            (search.value as? LoadState.Content)?.value?.tracks?.let { yieldAll(it) }
            yieldAll(library.value.recentlyPlayed)
        })

    suspend fun fetchHomeSectionItems(browseId: String, params: String = "") = homeFeed.sectionItems(browseId, params)

    /** Real podcast suggestions from catalog search, for the Podcasts chip. */
    /**
     * Normal YouTube feed (Koda-style space): the account's subscriptions
     * first, then home suggestions. Falls back to catalog music videos only
     * when normal YouTube returns nothing (offline / signed out guest wall).
     */
    suspend fun videoSuggestions(): dev.sfg.orchard.mobile.ui.screens.VideoFeed {
        // Parallel: Principal must feel native-fast; subscriptions and
        // home are independent session requests, never sequential.
        val (subscriptions, home) = kotlinx.coroutines.coroutineScope {
            val subs = async {
                runCatching { graph.youtubeNormal.subscriptions() }
                    .getOrDefault(emptyList())
            }
            val homeFeed = async {
                runCatching { graph.youtubeNormal.home() }
                    .getOrDefault(emptyList())
            }
            subs.await() to homeFeed.await()
        }
        // No music fallback: this space is normal YouTube only.
        val subIds = subscriptions.map { it.stableId }.toSet()
        return dev.sfg.orchard.mobile.ui.screens.VideoFeed(
            subscriptions = subscriptions,
            home = home.filter { it.stableId !in subIds },
        )
    }

    suspend fun searchVideos(query: String): dev.sfg.orchard.mobile.ui.screens.VideoSearch {
        val q = query.trim()
        if (q.isBlank()) return dev.sfg.orchard.mobile.ui.screens.VideoSearch()
        // Normal YouTube search first: real videos and channels, not only music.
        val (channels, videos) = runCatching { graph.youtubeNormal.search(q) }
            .getOrDefault(emptyList<CatalogItem>() to emptyList())
        if (videos.isNotEmpty() || channels.isNotEmpty()) {
            return dev.sfg.orchard.mobile.ui.screens.VideoSearch(
                channels = channels,
                videos = videos,
            )
        }
        return dev.sfg.orchard.mobile.ui.screens.VideoSearch()
    }

    /** Opens a normal-YouTube channel by id and returns its videos. */
    suspend fun channelVideos(channelId: String, channelName: String): List<CatalogItem> =
        runCatching { graph.youtubeNormal.channelVideos(channelId, channelName) }
            .getOrDefault(emptyList())

    /** Cuenta section header; falls back to the session's name/avatar. */
    suspend fun videoAccount(): dev.sfg.orchard.mobile.ui.screens.VideoAccount? {
        val session = graph.auth.session() ?: return null
        val info = runCatching { graph.youtubeNormal.account() }.getOrNull()
        return dev.sfg.orchard.mobile.ui.screens.VideoAccount(
            name = info?.name?.ifBlank { session.displayName } ?: session.displayName,
            handle = info?.handle.orEmpty(),
            avatarUrl = info?.avatarUrl?.ifBlank { session.avatarUrl } ?: session.avatarUrl,
            channelId = info?.channelId.orEmpty(),
        )
    }

    /** Historial / Biblioteca / Shorts sections of normal YouTube. */
    suspend fun videoSection(kind: String): List<CatalogItem> = runCatching {
        when (kind) {
            "history" -> graph.youtubeNormal.history()
            "liked" -> graph.youtubeNormal.likedVideos()
            "watchLater" -> graph.youtubeNormal.watchLater()
            "shorts" -> graph.youtubeNormal.shorts()
            "playlists" -> graph.youtubeNormal.playlists()
            else -> if (kind.startsWith("playlist:")) {
                graph.youtubeNormal.playlistVideos(kind.removePrefix("playlist:"))
            } else emptyList()
        }
    }.getOrDefault(emptyList())

    /**
     * Native picture+sound streams for a normal-YouTube video or Short.
     * The direct InnerTube resolver goes first: the WEB_REMIX music
     * resolver gives no usable stream for normal uploads. Music resolver
     * stays as the last resort. Null when neither gives a stream; the UI
     * then tries the next height.
     */
    suspend fun resolveVideoStream(
        videoId: String,
    ): List<dev.sfg.orchard.mobile.playback.VideoStreams> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
          coroutineScope {
            // Provider audio resolves in parallel with the direct
            // clients: a long video needs it (direct sound is capped),
            // a Short does not and never waits for it.
            val providerAudio = async {
                runCatching { graph.streams.resolve(videoId) }.getOrNull()
            }
            val direct = runCatching { graph.directVideo.downloadCandidates(videoId) }
                .getOrDefault(emptyList())
            val combined = direct.firstOrNull { it.soundCapped }?.let { capped ->
                providerAudio.await()?.let { audio ->
                    dev.sfg.orchard.mobile.playback.VideoStreams(
                        picture = capped.picture,
                        sound = audio,
                        height = capped.height,
                        heights = capped.heights,
                        source = "${capped.source} + audio proveedor",
                    )
                }
            }
            if (combined == null) providerAudio.cancel()
            val providerVideo = if (combined == null && direct.none { !it.soundCapped }) {
                runCatching { graph.streams.resolveVideo(videoId, 720) }.getOrNull()
                    ?.copy(source = "proveedor 720p")
            } else {
                null
            }
            listOfNotNull(combined) + direct + listOfNotNull(providerVideo)
          }
        }

    /** Like state/counts, comments and posting for one video or Short. */
    suspend fun videoSocial(videoId: String) =
        runCatching { graph.youtubeSocial.social(videoId) }
            .getOrDefault(dev.sfg.orchard.mobile.youtube.VideoSocial())

    suspend fun setVideoLiked(videoId: String, liked: Boolean): Boolean =
        runCatching { graph.youtubeSocial.setLiked(videoId, liked) }.getOrDefault(false)

    suspend fun videoComments(videoId: String) =
        runCatching { graph.youtubeSocial.comments(videoId) }.getOrDefault(emptyList())

    suspend fun postVideoComment(videoId: String, text: String): Boolean =
        runCatching { graph.youtubeSocial.postComment(videoId, text) }.getOrDefault(false)

    /** Pauses the music so a video's own sound never overlaps it. */
    fun pausePlayback() =
        transport.remoteOrLocal({ graph.connect.command("pause") }, local::pause)

    fun downloadAudioQuality(track: Track, quality: AudioQuality) {
        updateSettings(settings.value.copy(audioQuality = quality, cellularAudioQuality = quality))
        downloadTrack(track)
        showWarning("Descargando audio en calidad ${if (quality == AudioQuality.HIGH) "alta" else "normal"}: ${track.title}")
    }

    /**
     * Downloads a normal video as ONE playable MP4 (picture + sound
     * muxed) in Movies/SONIQRA, listed in Descargas with island
     * progress. Routes, in order: provider picture+sound (PO token,
     * uncapped), direct 720p+ picture with provider sound, direct
     * uncapped candidate. Every file is fetched in bounded Range
     * chunks: a plain GET is refused 403 by googlevideo (verified
     * live), which is why downloads used to fail outright, and
     * direct sound/low picture are cut past ~1 MB without the
     * provider token. Completeness is checked against the known
     * content length before muxing; a route that fails falls
     * through to the next instead of dying.
     */
    fun downloadVideoFile(track: Track, maxHeight: Int) {
        val videoId = track.musicVideoId.ifBlank { track.id }
        showWarning("Descargando video ${maxHeight}p: ${track.title}")
        fun setVideoItem(item: DownloadItem) {
            mutableVideoDownloads.value =
                listOf(item) + mutableVideoDownloads.value.filter { it.track.id != item.track.id }
        }
        setVideoItem(DownloadItem(track, dev.sfg.orchard.mobile.download.DownloadStatus.DOWNLOADING))
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val dir = java.io.File(
                getApplication<android.app.Application>()
                    .getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES), "SONIQRA",
            ).apply { mkdirs() }
            val base = track.title.ifBlank { videoId }
                .replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { videoId }
            // Provider (PO token) first for real, fresh player/token;
            // direct routes only after it, each candidate in turn.
            // A 403 mid-file re-resolves a fresh URL and resumes at
            // the same byte with smaller ranges instead of insisting
            // on the condemned URL (20037 died at byte 3145728).
            class Route(
                val name: String,
                val streams: dev.sfg.orchard.mobile.playback.VideoStreams,
                val refreshPicture: () -> dev.sfg.orchard.mobile.playback.ResolvedStream?,
                val refreshSound: () -> dev.sfg.orchard.mobile.playback.ResolvedStream?,
            )
            fun providerRoute(height: Int): Route? {
                val streams = runCatching {
                    graph.streams.resolveVideoFresh(videoId, height)
                }.getOrNull() ?: return null
                return Route(
                    "proveedor ${height}p",
                    streams,
                    { runCatching { graph.streams.resolveVideoFresh(videoId, height).picture }.getOrNull() },
                    { runCatching { graph.streams.resolveVideoFresh(videoId, height).sound }.getOrNull() },
                )
            }
            var directIndex = 0
            // All clients' sources, resolved once per download; a 403
            // refresh re-resolves for genuinely fresh URLs (the cache
            // used to hand back the same condemned URL, 20041).
            var directCache: List<dev.sfg.orchard.mobile.playback.VideoStreams>? = null
            fun directSources(fresh: Boolean): List<dev.sfg.orchard.mobile.playback.VideoStreams> {
                if (fresh) directCache = null
                return directCache ?: runCatching {
                    graph.directVideo.downloadCandidates(videoId)
                }.getOrDefault(emptyList()).also { directCache = it }
            }
            val routeFactories = mutableListOf<Pair<String, () -> Route?>>(
                "proveedor" to { providerRoute(maxHeight) },
                "proveedor 360p" to {
                    if (maxHeight == 360) null else providerRoute(360)
                },
                "directo + audio proveedor" to {
                    val direct = directSources(fresh = true)
                    val picture = direct.firstOrNull { it.height >= 720 } ?: direct.firstOrNull()
                    val audio = runCatching {
                        graph.streams.resolveAuthenticatedDirect(videoId)
                    }.getOrNull()
                    if (picture != null && audio != null) {
                        Route(
                            "directo ${picture.height}p + audio proveedor",
                            picture.copy(sound = audio, soundCapped = false),
                            {
                                directSources(fresh = true)
                                    .firstOrNull { it.height == picture.height }?.picture
                            },
                            {
                                runCatching {
                                    graph.streams.resolveAuthenticatedDirect(videoId)
                                }.getOrNull()
                            },
                        )
                    } else {
                        null
                    }
                },
            )
            // Every direct candidate gets its own turn, not just one.
            repeat(12) {
                routeFactories += "directo" to {
                    val direct = directSources(fresh = true)
                        .filter { !it.soundCapped }
                    val candidate = direct.getOrNull(directIndex++)
                    candidate?.let {
                        Route(
                            "directo ${it.source}",
                            it,
                            {
                                directSources(fresh = true)
                                    .firstOrNull { c -> c.height == it.height }?.picture
                            },
                            {
                                directSources(fresh = true)
                                    .firstOrNull { c -> c.height == it.height }?.sound
                            },
                        )
                    }
                }
            }
            val errors = mutableListOf<String>()
            var lastError = "sin fuentes"
            for ((routeName, resolve) in routeFactories) {
                val route = resolve()
                if (route == null) {
                    errors += "$routeName: sin fuentes"
                    continue
                }
                val streams = route.streams
                val result = runCatching {
                    val totalBytes = streams.picture.contentLength +
                        if (streams.picture.url == streams.sound.url) 0 else streams.sound.contentLength
                    var doneBytes = 0L
                    var lastReportMs = 0L
                    fun report() {
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs < 500) return
                        lastReportMs = now
                        setVideoItem(
                            DownloadItem(
                                track,
                                dev.sfg.orchard.mobile.download.DownloadStatus.DOWNLOADING,
                                progress = if (totalBytes > 0) {
                                    (doneBytes.toFloat() / totalBytes).coerceIn(0f, 0.98f)
                                } else {
                                    0f
                                },
                                bytesDownloaded = doneBytes,
                                totalBytes = totalBytes,
                            ),
                        )
                    }
                    fun fetch(
                        stream: dev.sfg.orchard.mobile.playback.ResolvedStream,
                        file: java.io.File,
                        refresh: () -> dev.sfg.orchard.mobile.playback.ResolvedStream?,
                    ) {
                        var current = stream
                        val total = stream.contentLength
                        // Resume the partial from an earlier route/attempt
                        // instead of truncating it (16 MB -> 1.8 MB, 20048).
                        if (total > 0 && file.length() > total) file.delete()
                        var got = if (total > 0) file.length() else 0L
                        doneBytes += got
                        var chunkBytes = RANGE_CHUNK_BYTES
                        var refreshesLeft = 100
                        java.io.FileOutputStream(file, got > 0).use { output ->
                            while (total <= 0 || got < total) {
                                val want = if (total > 0) {
                                    minOf(chunkBytes, total - got)
                                } else {
                                    chunkBytes
                                }
                                val end = got + want - 1
                                var chunk: ByteArray? = null
                                var lastCode = 0
                                var refused = false
                                repeat(3) {
                                    if (chunk != null) return@repeat
                                    runCatching {
                                        val conn = java.net.URL(current.url)
                                            .openConnection() as java.net.HttpURLConnection
                                        current.requestHeaders.forEach { (k, v) ->
                                            conn.setRequestProperty(k, v)
                                        }
                                        conn.setRequestProperty("Range", "bytes=$got-$end")
                                        conn.connectTimeout = 15_000
                                        conn.readTimeout = 30_000
                                        lastCode = conn.responseCode
                                        if (lastCode == 200 || lastCode == 206) {
                                            conn.inputStream.use { input ->
                                                // A 200 ignores Range: skip
                                                // what we already have and
                                                // take only this chunk.
                                                var skip = if (lastCode == 200) got else 0L
                                                while (skip > 0) {
                                                    val skipped = input.skip(skip)
                                                    if (skipped <= 0) break
                                                    skip -= skipped
                                                }
                                                val buffer = ByteArray(want.toInt())
                                                var read = 0
                                                while (read < buffer.size) {
                                                    val n = input.read(
                                                        buffer, read, buffer.size - read,
                                                    )
                                                    if (n < 0) break
                                                    read += n
                                                }
                                                chunk = buffer.copyOf(read)
                                            }
                                        } else if (lastCode == 401 || lastCode == 403 ||
                                            lastCode == 410
                                        ) {
                                            refused = true
                                        }
                                    }
                                }
                                val data = chunk
                                if (data == null) {
                                    // Refused URL: mint a fresh one and
                                    // resume at this byte, smaller ranges.
                                    val fresh = if (refused && refreshesLeft > 0) {
                                        refreshesLeft--
                                        runCatching { refresh() }.getOrNull()
                                    } else {
                                        null
                                    }
                                    if (fresh != null &&
                                        (total <= 0 || fresh.contentLength <= 0 ||
                                            fresh.contentLength == total)
                                    ) {
                                        current = fresh
                                        chunkBytes = maxOf(64L * 1024, chunkBytes / 2)
                                        continue
                                    }
                                    error("HTTP $lastCode en el byte $got")
                                }
                                if (data.isEmpty()) break
                                output.write(data)
                                if (chunkBytes < RANGE_CHUNK_BYTES) {
                                    chunkBytes = minOf(RANGE_CHUNK_BYTES, chunkBytes * 2)
                                }
                                got += data.size
                                doneBytes += data.size
                                report()
                                if (total <= 0 && data.size < want) break
                            }
                        }
                        check(total <= 0 || got == total) {
                            "descarga incompleta: $got de $total bytes"
                        }
                    }
                    val outFile = java.io.File(dir, "$base-${streams.height}p.mp4")
                    if (streams.picture.url == streams.sound.url) {
                        fetch(streams.picture, outFile, route.refreshPicture)
                    } else {
                        // Partials keyed by video+size survive a failed
                        // route; the next fresh route resumes them.
                        val picFile = java.io.File(dir, ".$videoId-${streams.height}p-${streams.picture.contentLength}-pic.part")
                        val audFile = java.io.File(dir, ".$videoId-${streams.sound.contentLength}-aud.part")
                        fetch(streams.picture, picFile, route.refreshPicture)
                        fetch(streams.sound, audFile, route.refreshSound)
                        muxMp4(picFile, audFile, outFile)
                        picFile.delete()
                        audFile.delete()
                    }
                    check(outFile.length() > 0) { "archivo vacío" }
                    outFile to streams.height
                }
                val done = result.getOrNull()
                if (done != null) {
                    val (outFile, height) = done
                    setVideoItem(
                        DownloadItem(
                            track,
                            dev.sfg.orchard.mobile.download.DownloadStatus.COMPLETED,
                            progress = 1f,
                            bytesDownloaded = outFile.length(),
                            totalBytes = outFile.length(),
                            filePath = outFile.absolutePath,
                            mimeType = "video/mp4",
                            downloadedAtMs = System.currentTimeMillis(),
                        ),
                    )
                    showWarning("Video descargado en ${height}p con sonido en Movies/SONIQRA")
                    return@launch
                }
                errors += "${route.name}: ${result.exceptionOrNull()?.message ?: "error"}"
                lastError = errors.joinToString("; ")
            }
            setVideoItem(
                DownloadItem(
                    track,
                    dev.sfg.orchard.mobile.download.DownloadStatus.FAILED,
                    errorMessage = "No se pudo descargar: $lastError",
                ),
            )
            showWarning("No se pudo descargar el video. Inténtalo otra vez.")
        }
    }

    /** Muxes separate avc1 picture + mp4a sound files into one MP4. */
    private fun muxMp4(picture: java.io.File, sound: java.io.File, out: java.io.File) {
        val picExtractor = android.media.MediaExtractor()
        val audExtractor = android.media.MediaExtractor()
        var muxer: android.media.MediaMuxer? = null
        try {
            picExtractor.setDataSource(picture.absolutePath)
            audExtractor.setDataSource(sound.absolutePath)
            fun trackOf(extractor: android.media.MediaExtractor, prefix: String): Int {
                for (i in 0 until extractor.trackCount) {
                    val mime = extractor.getTrackFormat(i)
                        .getString(android.media.MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith(prefix)) return i
                }
                error("sin pista $prefix para unir")
            }
            val picTrack = trackOf(picExtractor, "video/")
            val audTrack = trackOf(audExtractor, "audio/")
            picExtractor.selectTrack(picTrack)
            audExtractor.selectTrack(audTrack)
            muxer = android.media.MediaMuxer(
                out.absolutePath,
                android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
            )
            val outPic = muxer.addTrack(picExtractor.getTrackFormat(picTrack))
            val outAud = muxer.addTrack(audExtractor.getTrackFormat(audTrack))
            muxer.start()
            val buffer = java.nio.ByteBuffer.allocate(1024 * 1024)
            fun pump(extractor: android.media.MediaExtractor, outTrack: Int) {
                val info = android.media.MediaCodec.BufferInfo()
                while (true) {
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = extractor.sampleTime
                    info.flags = if (
                        extractor.sampleFlags and
                        android.media.MediaExtractor.SAMPLE_FLAG_SYNC != 0
                    ) {
                        android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    muxer.writeSampleData(outTrack, buffer, info)
                    extractor.advance()
                }
            }
            pump(picExtractor, outPic)
            pump(audExtractor, outAud)
            muxer.stop()
        } finally {
            runCatching { muxer?.release() }
            picExtractor.release()
            audExtractor.release()
        }
    }

    suspend fun podcastSuggestions(): List<CatalogItem> = runCatching {
        val r = graph.catalogRouter.search("podcast")
        (r.playlists.map { CatalogItem.Collection(it) } +
            r.albums.map { CatalogItem.Record(it) } +
            r.tracks.map { CatalogItem.Song(it) }).distinctBy { it.stableId }.take(20)
    }.getOrDefault(emptyList())

    suspend fun fetchSectionItems(browseId: String, params: String = ""): List<CatalogItem> {
        if (browseId.isBlank()) return emptyList()
        return runCatching { graph.catalogRouter.sectionItems(browseId, params) }.getOrDefault(emptyList())
    }

    /** The transition Adaptive mix has planned out of the current track, for the scrubber. */
    val transitionMarker = graph.transitionMarker

    fun play(track: Track, contextTitle: String = "") = launcher.play(track, contextTitle)
    fun startMix(track: Track) = launcher.startMix(track)
    fun playAll(
        tracks: List<Track>,
        startIndex: Int = 0,
        contextTitle: String = "",
        shuffle: Boolean = false,
        stationId: String = "",
    ) = launcher.playAll(tracks, startIndex, contextTitle, shuffle, stationId)
    fun playFromSearch(query: String) = launcher.playFromSearch(query)
    fun shuffleAll(tracks: List<Track>, contextTitle: String = "", stationId: String = "") =
        launcher.shuffleAll(tracks, contextTitle, stationId)
    val bestMixJob: StateFlow<dev.sfg.orchard.mobile.model.BestMixJob?> get() = launcher.bestMixJob
    fun playBestMix(tracks: List<Track>, title: String, onProgress: (String) -> Unit = {}, onComplete: () -> Unit = {}) =
        launcher.playBestMix(tracks, title, onProgress, onComplete)
    fun bestMixUpcoming(onProgress: (String) -> Unit = {}, onComplete: () -> Unit = {}) =
        launcher.bestMixUpcoming(onProgress, onComplete)
    fun playCollection(id: String, contextTitle: String = "", shuffle: Boolean = false) =
        launcher.playCollection(id, contextTitle, shuffle)
    fun playItem(item: CatalogItem, shuffle: Boolean = false) = launcher.playItem(item, shuffle)

    fun saveDetail(detail: BrowseDetail) = details.save(detail)

    fun playNext(track: Track) = transport.playNext(track)
    fun addToQueue(track: Track) = transport.addToQueue(track)
    fun togglePlayback() = transport.togglePlayback()
    fun toggleMusicVideo() = transport.toggleMusicVideo()
    fun setVideoMaxHeight(height: Int) = transport.setVideoMaxHeight(height)
    fun playMusicVideo(track: Track, contextTitle: String = "") {
        play(track, contextTitle)
        transport.showMusicVideoWhenReady(track.id)
    }
    fun next() = transport.next()
    fun previous() = transport.previous()
    fun skipBack() = transport.skipBack()
    fun seek(positionMs: Long) = transport.seek(positionMs)
    fun toggleShuffle() = transport.toggleShuffle()
    fun cycleRepeat() = transport.cycleRepeat()
    fun playQueueIndex(index: Int) = transport.playQueueIndex(index)
    fun removeQueueIndex(index: Int) = transport.removeQueueIndex(index)
    fun moveQueueItem(from: Int, to: Int) = transport.moveQueueItem(from, to)
    fun clearUpcoming() = transport.clearUpcoming()
    fun clearQueue() = transport.clearQueue()

    fun startSleepTimer(minutes: Int) = sleepTimer.start(minutes)
    fun startSleepTimerAtEndOfTrack() = sleepTimer.startAtEndOfTrack()
    fun cancelSleepTimer() = sleepTimer.cancel()

    fun setAutoplayEnabled(enabled: Boolean) = autoplay.setEnabled(enabled)

    fun setRemoteVolume(volume: Float) =
        graph.connect.command("set_volume", JSONObject().put("volume", volume.coerceIn(0f, 1f).toDouble()))

    fun selectTarget(target: PlaybackTarget) = playbackTargets.select(target)

    /** Stops controlling another device; this phone becomes the player again. */
    fun disconnectDevice() = graph.connect.stopControlling()

    fun clearConnectMessage() = graph.connect.clearMessage()

    // Only this phone's name is ours to change; other devices name themselves.
    fun renameDevice(device: PlaybackDevice, newName: String) {
        if (device.isLocal) playbackTargets.renameLocal(newName)
    }
    fun toggleLiked(track: Track) = details.toggleLiked(track)
    val appleLibraryActive: StateFlow<Boolean> = graph.appleLibrary.enabled
    fun updateSettings(value: OrchardSettings) = graph.settings.updateSettings(value)

    fun refreshCacheSize() = cache.refresh()
    fun clearCache(onComplete: ((Long) -> Unit)? = null) = cache.clear(onComplete)

    fun beginSignIn() = graph.auth.beginSignIn()
    fun completeSignIn(cookie: String, visitorData: String, dataSyncId: String, accountIndex: Int = 0, switchingAccount: Boolean = false, pageAvatarUrl: String = "") =
        graph.auth.completeSignIn(cookie, visitorData, dataSyncId, accountIndex, switchingAccount, pageAvatarUrl)
    fun youtubeSession() = graph.auth.session()
    fun cancelSignIn() = graph.auth.cancelSignIn()
    fun signOut() = graph.auth.signOut()

    fun shareTrack(track: Track) =
        if (track.isLocal) showWarning("Files on your phone cannot be shared as links.") else songLinksCoordinator.shareTrack(track)
    fun shareCollection(detail: BrowseDetail) =
        if (dev.sfg.orchard.mobile.local.isLocalCollectionId(detail.id)) showWarning("Music on your phone cannot be shared as links.")
        else songLinksCoordinator.shareCollection(detail)
    fun dismissShare() = songLinksCoordinator.dismissShare()

    fun showWarning(message: String, durationMs: Long = 8_000L) = warnings.show(message, durationMs)
    fun dismissWarning() = warnings.dismiss()

    fun handleIncomingLink(rawUrl: String, onNavigateDetail: (String) -> Unit = {}) {
        viewModelScope.launch {
            when (val resolution = songLinksCoordinator.resolveLink(rawUrl)) {
                is LinkResolution.PlayTrack -> play(resolution.track, "Shared link")
                is LinkResolution.OpenCollection -> {
                    openDetail(resolution.browseId)
                    onNavigateDetail(resolution.browseId)
                }
                null -> Unit
            }
        }
    }
    override fun onCleared() {
        party.leaveParty(closeRoom = false)
        local.close()
    }

    private fun observeAuthentication() {
        viewModelScope.launch {
            auth.collect { state ->
                if (state is AuthState.SignedIn) {
                    graph.library.refreshSignedInLibrary()
                    refreshHome()
                }
            }
        }
    }

    private fun observeDiscordPresence() {
        viewModelScope.launch {
            combine(playback, settings) { snap, set -> snap to set }.collectLatest { (snap, set) ->
                graph.discordPresence.setEnabled(set.discordPresenceEnabled)
                if (set.discordPresenceEnabled) {
                    graph.discordPresence.updatePlayback(snap)
                }
            }
        }
    }

    private fun observeWarnings() {
        viewModelScope.launch { graph.warningEvent.collect { showWarning(it) } }
        viewModelScope.launch { party.messages.collect { showWarning(it) } }
    }

    fun connectLastfm(context: android.content.Context) = accountLinks.connectLastfm(context)
    fun completeLastfmConnection() = accountLinks.completeLastfmConnection()
    fun disconnectLastfm() = graph.lastfm.disconnect()
    fun connectListenBrainz(token: String) = accountLinks.connectListenBrainz(token)
    fun disconnectListenBrainz() = graph.listenBrainz.disconnect()

    fun createListeningParty() = viewModelScope.launch {
        runCatching { party.createParty() }
            .onFailure { showWarning(it.message ?: "Could not start the listening party.") }
    }

    fun joinListeningParty(code: String) = viewModelScope.launch {
        runCatching { party.joinParty(code) }
            .onFailure { showWarning(it.message ?: "Could not join that listening party.") }
    }

    fun leaveListeningParty() = party.leaveParty()

    fun transferListeningPartyHost(participantId: String) = party.transferHost(participantId)
    private companion object {
        const val TAG = "OrchardViewModel"
    }
}

private const val RANGE_CHUNK_BYTES = 256L * 1024

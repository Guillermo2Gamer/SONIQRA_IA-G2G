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
        val subscriptions = runCatching { graph.youtubeNormal.subscriptions() }
            .getOrDefault(emptyList())
        var home = runCatching { graph.youtubeNormal.home() }.getOrDefault(emptyList())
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
            else -> emptyList()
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
            val direct = runCatching { graph.directVideo.candidates(videoId) }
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

    /** Downloads the picture (and its separate soundtrack) at up to [maxHeight] lines. */
    fun downloadVideoFile(track: Track, maxHeight: Int) {
        val videoId = track.musicVideoId.ifBlank { track.id }
        showWarning("Descargando video ${maxHeight}p: ${track.title}")
        fun setVideoItem(item: DownloadItem) {
            mutableVideoDownloads.value =
                listOf(item) + mutableVideoDownloads.value.filter { it.track.id != item.track.id }
        }
        setVideoItem(DownloadItem(track, dev.sfg.orchard.mobile.download.DownloadStatus.DOWNLOADING))
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val streams = graph.streams.resolveVideo(videoId, maxHeight)
                val dir = java.io.File(
                    getApplication<android.app.Application>()
                        .getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES), "SONIQRA",
                ).apply { mkdirs() }
                val base = track.title.ifBlank { videoId }
                    .replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { videoId }
                var doneBytes = 0L
                fun save(stream: dev.sfg.orchard.mobile.playback.ResolvedStream, suffix: String) {
                    val conn = java.net.URL(stream.url).openConnection() as java.net.HttpURLConnection
                    stream.requestHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                    val total = conn.contentLengthLong.coerceAtLeast(0L)
                    conn.inputStream.use { input ->
                        java.io.File(dir, "$base-${streams.height}p$suffix").outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var read: Int
                            var fileBytes = 0L
                            while (input.read(buffer).also { read = it } > 0) {
                                output.write(buffer, 0, read)
                                fileBytes += read
                                val overall = doneBytes + fileBytes
                                setVideoItem(
                                    DownloadItem(
                                        track,
                                        dev.sfg.orchard.mobile.download.DownloadStatus.DOWNLOADING,
                                        progress = if (total > 0) (fileBytes.toFloat() / total).coerceIn(0f, 1f) else 0f,
                                        bytesDownloaded = overall,
                                        totalBytes = doneBytes + total,
                                    ),
                                )
                            }
                            doneBytes += fileBytes
                        }
                    }
                }
                save(streams.picture, ".mp4")
                save(streams.sound, "-audio.m4a")
                streams.height
            }.onSuccess { height ->
                val current = mutableVideoDownloads.value.firstOrNull { it.track.id == track.id }
                setVideoItem(
                    (current ?: DownloadItem(track)).copy(
                        status = dev.sfg.orchard.mobile.download.DownloadStatus.COMPLETED,
                        progress = 1f,
                    ),
                )
                showWarning("Video descargado en ${height}p (con su audio aparte) en Movies/SONIQRA")
            }.onFailure {
                setVideoItem(
                    DownloadItem(
                        track,
                        dev.sfg.orchard.mobile.download.DownloadStatus.FAILED,
                        errorMessage = "No se pudo descargar el video",
                    ),
                )
                showWarning("No se pudo descargar el video. Inténtalo otra vez.")
            }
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

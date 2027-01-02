package dev.sfg.orchard.mobile.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldDefaults
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.sfg.orchard.mobile.model.Artist
import dev.sfg.orchard.mobile.model.CatalogItem
import dev.sfg.orchard.mobile.ui.components.ArtworkTile
import dev.sfg.orchard.mobile.ui.components.soniqraFocus
import dev.sfg.orchard.mobile.ui.components.tr
import dev.sfg.orchard.mobile.ui.theme.CanopyColors
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

/**
 * YouTube-space state that must survive rotation and fullscreen.
 *
 * Rotating crosses the wide-layout threshold, so portrait Home and the
 * landscape/foldable Home are different compositions: every `remember`
 * inside either one is disposed and the page used to reload from zero
 * (feed refetched, scroll lost, player released). Fullscreen forces
 * landscape, so it hit the same wall. Like the tab state the navigation
 * already shares, this state lives outside both compositions; neither
 * orientation owns it, so neither can reset it.
 */
internal object SoniqraVideoState {
    val feed = mutableStateOf(VideoFeed())
    val feedLoading = mutableStateOf(false)
    val feedLoaded = mutableStateOf(false)
    /** One list state for both orientations, so scroll survives the switch. */
    val homeListState = androidx.compose.foundation.lazy.LazyListState()
    val relevantRowState = androidx.compose.foundation.ScrollState(0)
    val shortsPage = mutableStateOf(0)

    val query = mutableStateOf("")
    val searching = mutableStateOf(false)
    val channels = mutableStateOf<List<CatalogItem>>(emptyList())
    val searched = mutableStateOf<List<CatalogItem>?>(null)
    val shorts = mutableStateOf<List<CatalogItem.Song>>(emptyList())
    val shortsLoading = mutableStateOf(false)
    val shortsLoaded = mutableStateOf(false)
    val account = mutableStateOf<VideoAccount?>(null)
    val accountLoaded = mutableStateOf(false)
    val historyVideos = mutableStateOf<List<CatalogItem.Song>>(emptyList())
    val likedVideos = mutableStateOf<List<CatalogItem.Song>>(emptyList())
    val watchLaterVideos = mutableStateOf<List<CatalogItem.Song>>(emptyList())
    val playlists = mutableStateOf<List<CatalogItem.Collection>>(emptyList())
    val openPlaylist = mutableStateOf<CatalogItem.Collection?>(null)
    val playlistVideos = mutableStateOf<List<CatalogItem.Song>>(emptyList())
    val libraryLoading = mutableStateOf(false)
    val openChannel = mutableStateOf<CatalogItem.Performer?>(null)
    val channelVideos = mutableStateOf<List<CatalogItem.Song>>(emptyList())
    val channelLoading = mutableStateOf(false)
    val playingId = mutableStateOf<String?>(null)
    /** Tab/category where the playing video lives (floating PiP). */
    val playingTab = mutableStateOf(0)
    /** Floating mini player shown after leaving the video's category. */
    val floating = mutableStateOf(false)
    /** True in system PiP: only the video shows, no chrome/island/hints. */
    val inPip = mutableStateOf(false)
    /** Player bounds for PiP sourceRectHint. */
    @Volatile var pipBounds: android.graphics.Rect? = null
    /** True while the YouTube web fallback is really playing. */
    val webPlaying = mutableStateOf(false)
    val playingFromRelevant = mutableStateOf(false)
    val downloadFor = mutableStateOf<CatalogItem.Song?>(null)
    val lastTab = mutableStateOf(-1)
    /** Internal gamepad keyboard for video search (no system keyboard). */
    val keyboardOpen = mutableStateOf(false)
    /** Suscripciones avatar row fallback filter (channel name) when the
     *  payload carried no channel id to open the channel for real. */
    val channelFilter = mutableStateOf<String?>(null)
}

/** True while the SONIQRA video player is really playing (PiP gate). */
internal fun soniqraVideoPlaying(): Boolean =
    SoniqraVideoState.playingId.value != null &&
        (SoniqraPlayerState.player?.let {
            it.playWhenReady &&
                it.playbackState != androidx.media3.common.Player.STATE_ENDED
        } == true || SoniqraVideoState.webPlaying.value ||
            // Web fallback open (20061): switching apps must enter
            // PiP/background even if the page momentarily reports
            // paused (rotation pause made webPlaying false and the
            // video simply died when Guille changed app).
            SoniqraPlayerState.showEmbed.value)

/**
 * YouTube space, separate from YouTube Music. The single "YouTube" title and
 * the single "Música" button live in the Home header; this space only shows
 * subscriptions, normal-YouTube suggestions, search and the embedded player.
 */
@Composable
internal fun SoniqraVideosSpace(
    feed: VideoFeed,
    loading: Boolean,
    onSearch: (suspend (String) -> VideoSearch)? = null,
    /** Opens a channel by id: (channelId, channelName) -> its videos. */
    onOpenChannel: (suspend (String, String) -> List<CatalogItem>)? = null,
    onFetchAccount: (suspend () -> VideoAccount?)? = null,
    /** Sections by kind: "history", "liked", "watchLater", "shorts". */
    onFetchSection: (suspend (String) -> List<CatalogItem>)? = null,
    onDownloadAudio: ((dev.sfg.orchard.mobile.model.Track, dev.sfg.orchard.mobile.model.AudioQuality) -> Unit)? = null,
    onDownloadVideo: ((dev.sfg.orchard.mobile.model.Track, Int) -> Unit)? = null,
    onResolveVideo: (suspend (String) -> List<dev.sfg.orchard.mobile.playback.VideoStreams>)? = null,
    onVideoSocial: VideoSocialActions? = null,
    onPauseMusic: (() -> Unit)? = null,
) {
    // Preload the warm YouTube WebView/session as soon as the space
    // opens, so the first video does not pay a cold WebView (~10 s).
    val warmContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { SoniqraWebWarm.warm(warmContext) }
    var query by SoniqraVideoState.query
    var searching by SoniqraVideoState.searching
    var channels by SoniqraVideoState.channels
    var searched by SoniqraVideoState.searched
    val scope = rememberCoroutineScope()
    fun runSearch(q: String) {
        val search = onSearch ?: return
        if (q.isBlank()) return
        searching = true
        scope.launch {
            val result = runCatching { search(q) }.getOrDefault(VideoSearch())
            channels = result.channels
            searched = result.videos
            searching = false
        }
    }
    val videos = (searched ?: feed.home).filterIsInstance<CatalogItem.Song>()
    val subscriptionVideos = if (searched == null) feed.subscriptions.filterIsInstance<CatalogItem.Song>() else emptyList()
    // Sections: 0 Principal, 1 Suscripciones, 2 Shorts, 3 Crear,
    // 4 Mi perfil/Historial. The section lives in shared state because the
    // navigation itself drives it: in YouTube mode the sidebar (horizontal)
    // and the bottom bar (vertical) become these buttons, like YouTube.
    // There is no second tab row inside the space.
    val videoTab = SoniqraYouTubeTabState.current
    // Switching section from the navigation clears any active search so the
    // chosen section is what shows. Only a real switch clears it: rotating
    // recomposes this space in the other orientation with the same tab,
    // and that must not wipe the search, feed or scroll.
    LaunchedEffect(videoTab) {
        if (SoniqraVideoState.lastTab.value != videoTab) {
            SoniqraVideoState.lastTab.value = videoTab
            searched = null
            channels = emptyList()
            query = ""
            SoniqraVideoState.channelFilter.value = null
        }
    }
    // Shorts (2), Crear (3) and Cuenta/Historial/Biblioteca (4) load lazily
    // the first time their tab is opened.
    var shorts by SoniqraVideoState.shorts
    var shortsLoading by SoniqraVideoState.shortsLoading
    var shortsLoaded by SoniqraVideoState.shortsLoaded
    var account by SoniqraVideoState.account
    var accountLoaded by SoniqraVideoState.accountLoaded
    var historyVideos by SoniqraVideoState.historyVideos
    var likedVideos by SoniqraVideoState.likedVideos
    var watchLaterVideos by SoniqraVideoState.watchLaterVideos
    var playlists by SoniqraVideoState.playlists
    var openPlaylist by SoniqraVideoState.openPlaylist
    var playlistVideos by SoniqraVideoState.playlistVideos
    var libraryLoading by SoniqraVideoState.libraryLoading
    // Fetch the account as soon as the space opens (not only on the
    // Mi perfil tab) so the sidebar can show the account photo on
    // "Mi perfil", like YouTube's native profile button.
    LaunchedEffect(Unit) {
        if (account == null && onFetchAccount != null) {
            account = runCatching { onFetchAccount.invoke() }.getOrNull()
        }
    }
    LaunchedEffect(videoTab) {
        if (videoTab == 2) onPauseMusic?.invoke()
        if (videoTab == 2 && !shortsLoaded && onFetchSection != null) {
            shortsLoading = true
            shorts = runCatching { onFetchSection("shorts") }.getOrDefault(emptyList())
                .filterIsInstance<CatalogItem.Song>()
            // An empty answer is not "loaded": leaving the tab and coming
            // back retries instead of showing the empty message forever.
            shortsLoaded = shorts.isNotEmpty()
            shortsLoading = false
        }
        if (videoTab == 4 && !accountLoaded) {
            libraryLoading = true
            account = runCatching { onFetchAccount?.invoke() }.getOrNull()
            if (onFetchSection != null) {
                historyVideos = runCatching { onFetchSection("history") }.getOrDefault(emptyList())
                    .filterIsInstance<CatalogItem.Song>()
                likedVideos = runCatching { onFetchSection("liked") }.getOrDefault(emptyList())
                    .filterIsInstance<CatalogItem.Song>()
                watchLaterVideos = runCatching { onFetchSection("watchLater") }.getOrDefault(emptyList())
                    .filterIsInstance<CatalogItem.Song>()
                playlists = runCatching { onFetchSection("playlists") }.getOrDefault(emptyList())
                    .filterIsInstance<CatalogItem.Collection>()
            }
            accountLoaded = true
            libraryLoading = false
        }
    }
    // Open channel: tapping a channel enters it for real (by channelId),
    // it no longer just searches the channel's name again.
    var openChannel by SoniqraVideoState.openChannel
    var channelVideos by SoniqraVideoState.channelVideos
    var channelLoading by SoniqraVideoState.channelLoading
    fun enterChannel(channel: CatalogItem.Performer) {
        val fetch = onOpenChannel ?: return
        openChannel = channel
        channelVideos = emptyList()
        channelLoading = true
        scope.launch {
            val result = runCatching { fetch(channel.artist.id, channel.title) }
                .getOrDefault(emptyList())
            // Ignore a late answer if the user already went back / elsewhere.
            if (openChannel?.artist?.id == channel.artist.id) {
                channelVideos = result.filterIsInstance<CatalogItem.Song>()
                channelLoading = false
            }
        }
    }
    fun leaveChannel() {
        openChannel = null
        channelVideos = emptyList()
        channelLoading = false
    }
    BackHandler(enabled = openChannel != null) { leaveChannel() }
    var playingId by SoniqraVideoState.playingId
    // The same video can sit in both subscription sections; remember which
    // one was tapped so the player opens there and only there.
    var playingFromRelevant by SoniqraVideoState.playingFromRelevant
    fun play(item: CatalogItem.Song, fromRelevant: Boolean = false) {
        onPauseMusic?.invoke()
        playingId = videoEmbedId(item)
        playingFromRelevant = fromRelevant
        SoniqraVideoState.playingTab.value = videoTab
        SoniqraVideoState.floating.value = false
    }
    // Floating PiP on category change (20055): leaving the tab where
    // the video plays keeps it in the floating window instead of
    // losing the picture; coming back to its tab docks it inline.
    LaunchedEffect(videoTab) {
        if (playingId != null) {
            SoniqraVideoState.floating.value =
                videoTab != SoniqraVideoState.playingTab.value
        }
    }
    var downloadFor by SoniqraVideoState.downloadFor

    // Shorts is immersive like YouTube: no header, no search row, no page
    // padding. The feed fills the useful area; navigation stays below it
    // (vertical) or in the sidebar (horizontal), and the mini player is
    // hidden by the chrome while this tab is active.
    if (videoTab == 2 && openChannel == null) {
        CompositionLocalProvider(
            LocalVideoResolver provides onResolveVideo,
            LocalVideoSocial provides onVideoSocial,
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                ShortsFeed(
                    shorts = shorts,
                    loading = shortsLoading,
                    onDownload = { downloadFor = it },
                )
                downloadFor?.let { target ->
                    DownloadChoices(
                        target = target,
                        onDownloadAudio = onDownloadAudio,
                        onDownloadVideo = onDownloadVideo,
                        onClose = { downloadFor = null },
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                    )
                }
            }
        }
        return
    }

    CompositionLocalProvider(
        LocalVideoResolver provides onResolveVideo,
        LocalVideoSocial provides onVideoSocial,
    ) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        if (openChannel != null) {
            // Channel view header: back, avatar and name. Search/feed state
            // underneath is untouched, so Volver returns exactly there.
            val channel = openChannel!!
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .soniqraFocus(RoundedCornerShape(999.dp))
                        .clickable { leaveChannel() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) { Text("← Volver", color = CanopyColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
            ) {
                ArtworkTile(channel.artworkUrl, channel.title, Modifier.size(64.dp).clip(CircleShape), 999)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(
                        channel.title,
                        color = CanopyColors.Text,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Videos del canal", color = CanopyColors.MutedStrong, fontSize = 13.sp)
                }
            }
        } else {
        // Suscripciones avatar row (20052), like normal YouTube: the
        // subscribed channels as a sliding row of avatars above the
        // search bar and "Mas relevantes". Derived from the feed's own
        // videos (channel id + avatar parsed per card); tapping one
        // opens its channel, or filters by name when no id came.
        val subscribedChannels = if (videoTab == 1 && searched == null) {
            subscriptionVideos
                .filter { it.track.artist.isNotBlank() }
                .distinctBy { it.track.artistId.ifBlank { it.track.artist } }
                .map { item ->
                    CatalogItem.Performer(
                        Artist(
                            id = item.track.artistId,
                            name = item.track.artist,
                            artworkUrl = item.track.artists.firstOrNull()?.artworkUrl.orEmpty(),
                        ),
                    )
                }
        } else {
            emptyList()
        }
        if (subscribedChannels.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                subscribedChannels.forEach { channel ->
                    Column(
                        Modifier.width(64.dp)
                            .soniqraFocus(RoundedCornerShape(14.dp))
                            .clickable {
                                if (channel.artist.id.isNotBlank()) {
                                    SoniqraVideoState.channelFilter.value = null
                                    enterChannel(channel)
                                } else {
                                    SoniqraVideoState.channelFilter.value =
                                        if (SoniqraVideoState.channelFilter.value == channel.title) {
                                            null
                                        } else {
                                            channel.title
                                        }
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ArtworkTile(
                            channel.artworkUrl, channel.title,
                            Modifier.size(52.dp).clip(CircleShape), 999,
                        )
                        Text(
                            channel.title, color = CanopyColors.Text, fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
        val compactSearch = videoTab == 1
        val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        fun closeKeyboard() {
            SoniqraVideoState.keyboardOpen.value = false
            // Focus returns to the search field so D-pad keeps moving
            // from where Guille was instead of getting lost (20052).
            scope.launch {
                kotlinx.coroutines.delay(60)
                runCatching { searchFocus.requestFocus() }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                // Internal keyboard only: the system keyboard trapped the
                // gamepad and B left the app. Tapping / A opens ours below.
                // The field itself never takes focus (20052): focus sat
                // inside the read-only field and D-pad could not leave it
                // to anywhere. The overlay below owns focus instead.
                readOnly = true,
                placeholder = {
                    Text(
                        tr("Buscar canales o videos", "Search channels or videos"),
                        color = CanopyColors.MutedStrong,
                        fontSize = if (compactSearch) 13.sp else 15.sp,
                        maxLines = 1,
                    )
                },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = if (compactSearch) 13.sp else 15.sp,
                ),
                modifier = Modifier.fillMaxWidth()
                    .then(if (compactSearch) Modifier.height(48.dp) else Modifier)
                    .focusProperties { canFocus = false },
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
                Modifier.matchParentSize()
                    .focusRequester(searchFocus)
                    .soniqraFocus(RoundedCornerShape(999.dp))
                    .onPreviewKeyEvent { event ->
                        // A / centre / Enter opens the internal keyboard
                        // and focus jumps to its first key; D-pad passes
                        // through so the field is never a trap.
                        if (event.type == KeyEventType.KeyDown &&
                            (event.key == Key.ButtonA ||
                                event.key == Key.DirectionCenter ||
                                event.key == Key.Enter)
                        ) {
                            SoniqraVideoState.keyboardOpen.value = true
                            true
                        } else {
                            false
                        }
                    }
                    .clickable { SoniqraVideoState.keyboardOpen.value = true },
            )
            }
            Box(
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(LocalAccent.current)
                    .soniqraFocus(RoundedCornerShape(999.dp))
                    .clickable { runSearch(query) }
                    .padding(
                        horizontal = if (compactSearch) 13.dp else 16.dp,
                        vertical = if (compactSearch) 9.dp else 12.dp,
                    ),
            ) {
                Text(
                    if (searching) "…" else tr("Buscar", "Search"),
                    color = Color.Black, fontWeight = FontWeight.Bold,
                    fontSize = if (compactSearch) 13.sp else 15.sp,
                )
            }
        }
        SoniqraVideoState.channelFilter.value?.let { filterName ->
            if (videoTab == 1 && searched == null) {
                Row(
                    Modifier.padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(LocalAccent.current)
                            .soniqraFocus(RoundedCornerShape(999.dp))
                            .clickable { SoniqraVideoState.channelFilter.value = null }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            "$filterName  ×", color = Color.Black,
                            fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        if (SoniqraVideoState.keyboardOpen.value) {
            // Internal keyboard as a bottom sheet (20052): B, the
            // Cerrar key and tapping outside all close it; focus goes
            // to the first key on open and back to search on close.
            BackHandler { closeKeyboard() }
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { closeKeyboard() },
                properties = androidx.compose.ui.window.DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
            ) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                (event.key == Key.ButtonB || event.key == Key.Back)
                            ) {
                                closeKeyboard(); true
                            } else {
                                false
                            }
                        }
                        .clickable(
                            interactionSource = remember {
                                androidx.compose.foundation.interaction.MutableInteractionSource()
                            },
                            indication = null,
                        ) { closeKeyboard() },
                ) {
                    Column(
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                            // Taps on the sheet itself never close it.
                            .clickable(
                                interactionSource = remember {
                                    androidx.compose.foundation.interaction.MutableInteractionSource()
                                },
                                indication = null,
                            ) { },
                    ) {
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(1.dp, LocalAccent.current, RoundedCornerShape(999.dp))
                                .padding(horizontal = 18.dp, vertical = 13.dp),
                        ) {
                            Text(
                                query.ifBlank {
                                    tr("Buscar canales o videos", "Search channels or videos")
                                } + if (query.isBlank()) "" else "▏",
                                color = if (query.isBlank()) {
                                    CanopyColors.MutedStrong
                                } else {
                                    CanopyColors.Text
                                },
                                fontSize = 15.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        SoniqraInternalKeyboard(
                            onKey = { query += it },
                            onBackspace = {
                                if (query.isNotEmpty()) query = query.dropLast(1)
                            },
                            onSearch = {
                                closeKeyboard()
                                runSearch(query)
                            },
                            onClose = { closeKeyboard() },
                        )
                    }
                }
            }
        }
        if (channels.isNotEmpty()) {
            Text(tr("Canales", "Channels"), color = CanopyColors.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                channels.filterIsInstance<CatalogItem.Performer>().forEach { channel ->
                    Column(
                        Modifier.size(width = 76.dp, height = 104.dp)
                            .soniqraFocus(RoundedCornerShape(14.dp))
                            .clickable { enterChannel(channel) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ArtworkTile(channel.artworkUrl, channel.title, Modifier.size(56.dp).clip(CircleShape), 999)
                        Text(channel.title, color = CanopyColors.Text, fontSize = 12.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        }
        Spacer(Modifier.height(14.dp))

        downloadFor?.let { target ->
            DownloadChoices(
                target = target,
                onDownloadAudio = onDownloadAudio,
                onDownloadVideo = onDownloadVideo,
                onClose = { downloadFor = null },
            )
            Spacer(Modifier.height(16.dp))
        }

        when {
            openChannel != null && channelLoading -> Text(
                "Cargando videos del canal…",
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            openChannel != null && channelVideos.isEmpty() -> Text(
                "No salieron videos de este canal todavía. Toca Volver e inténtalo otra vez.",
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            openChannel != null -> VideoGrid(channelVideos, playingId, onDownload = { downloadFor = it }) {
                play(it)
            }
            searched != null -> Column {
                Text(
                    tr("Resultados", "Results"),
                    color = CanopyColors.Text,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                if (videos.isEmpty()) {
                    Text(
                        tr("No salieron videos para esa búsqueda.", "No videos for that search."),
                        color = CanopyColors.MutedStrong,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    VideoGrid(videos, playingId, onDownload = { downloadFor = it }) {
                        play(it)
                    }
                }
            }
            videoTab == 2 -> ShortsFeed(
                shorts = shorts,
                loading = shortsLoading,
                onDownload = { downloadFor = it },
            )
            videoTab == 3 -> CreateSection()
            videoTab == 4 -> AccountSection(
                account = account,
                loading = libraryLoading,
                history = historyVideos,
                liked = likedVideos,
                watchLater = watchLaterVideos,
                playlists = playlists,
                openPlaylist = openPlaylist,
                playlistVideos = playlistVideos,
                onOpenPlaylist = { pl ->
                    openPlaylist = pl
                    playlistVideos = emptyList()
                    scope.launch {
                        playlistVideos = runCatching {
                            onFetchSection?.invoke("playlist:" + pl.playlist.id)
                        }.getOrNull().orEmpty().filterIsInstance<CatalogItem.Song>()
                    }
                },
                playingId = playingId,
                onDownload = { downloadFor = it },
                onPlay = { play(it) },
                onOpenOwnChannel = { acc ->
                    enterChannel(
                        CatalogItem.Performer(
                            Artist(id = acc.channelId, name = acc.name, artworkUrl = acc.avatarUrl),
                        ),
                    )
                },
            )
            (loading || searching) && videos.isEmpty() && subscriptionVideos.isEmpty() -> Text(
                "Cargando videos…",
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            searched == null && videoTab == 1 && !loading && subscriptionVideos.isEmpty() -> Text(
                tr(
                    "No salieron videos de tus suscripciones todavía. Revisa que tu sesión esté iniciada.",
                    "No videos from your subscriptions yet. Check that you are signed in.",
                ),
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            videos.isEmpty() && subscriptionVideos.isEmpty() -> Text(
                tr(
                    "No salieron videos todavía. Revisa tu conexión y vuelve a tocar el botón de Videos.",
                    "No videos yet. Check your connection and tap the Videos button again.",
                ),
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            searched == null && videoTab == 0 && !loading && videos.isEmpty() -> Text(
                tr(
                    "No salieron videos para ti todavía. Revisa tu conexión.",
                    "No videos for you yet. Check your connection.",
                ),
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            // Tabs filter for real: Principal shows only the "Para ti" feed,
            // Suscripciones only subscription videos. Search results show
            // over either tab until a tab is tapped (which clears search).
            searched == null && videoTab == 1 -> SubscriptionsSections(
                videos = SoniqraVideoState.channelFilter.value?.let { name ->
                    subscriptionVideos.filter { it.track.artist == name }
                } ?: subscriptionVideos,
                playingId = playingId,
                playingFromRelevant = playingFromRelevant,
                onDownload = { downloadFor = it },
                onPlay = { item, fromRelevant -> play(item, fromRelevant) },
            )
            else -> Column {
                if (videos.isNotEmpty()) {
                    Text(
                        if (searched != null) tr("Resultados", "Results") else tr("Para ti", "For you"),
                        color = CanopyColors.Text,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    VideoGrid(videos, playingId, onDownload = { downloadFor = it }) {
                        play(it)
                    }
                }
            }
        }
        Spacer(Modifier.height(190.dp))
    }
    }
}

/** Download quality choices for one video, shared by grid and Shorts. */
@Composable
private fun DownloadChoices(
    target: CatalogItem.Song,
    onDownloadAudio: ((dev.sfg.orchard.mobile.model.Track, dev.sfg.orchard.mobile.model.AudioQuality) -> Unit)?,
    onDownloadVideo: ((dev.sfg.orchard.mobile.model.Track, Int) -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF14141E).copy(alpha = 0.92f)).border(1.dp, LocalAccent.current.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(16.dp),
    ) {
        Text("Descargar: ${target.title}", color = CanopyColors.Text, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        listOf(
            "Audio · calidad normal" to { onDownloadAudio?.invoke(target.track, dev.sfg.orchard.mobile.model.AudioQuality.NORMAL) },
            "Audio · calidad alta" to { onDownloadAudio?.invoke(target.track, dev.sfg.orchard.mobile.model.AudioQuality.HIGH) },
            "Video · 360p" to { onDownloadVideo?.invoke(target.track, 360) },
            "Video · 720p" to { onDownloadVideo?.invoke(target.track, 720) },
            "Video · 1080p" to { onDownloadVideo?.invoke(target.track, 1080) },
        ).forEach { (label, action) ->
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .soniqraFocus(RoundedCornerShape(12.dp))
                    .clickable { action(); onClose() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) { Text(label, color = CanopyColors.Text, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(8.dp))
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .soniqraFocus(RoundedCornerShape(12.dp))
                .clickable { onClose() }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Cancelar", color = CanopyColors.MutedStrong, fontWeight = FontWeight.Bold) }
    }
}

private val LocalVideoResolver =
    compositionLocalOf<(suspend (String) -> List<dev.sfg.orchard.mobile.playback.VideoStreams>)?> { null }

private fun videoEmbedId(item: CatalogItem.Song): String =
    item.track.musicVideoId.ifBlank { item.track.id }

/**
 * Immersive Shorts: YouTube's own native Shorts page, one single
 * layer, full area above SONIQRA navigation. Only YouTube's buttons
 * (like, comment, share, title) show; none of ours over them.
 */
@Composable
private fun ShortsFeed(
    shorts: List<CatalogItem.Song>,
    loading: Boolean,
    onDownload: (CatalogItem.Song) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                tr("Cargando Shorts…", "Loading Shorts…"),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        shorts.isEmpty() -> Box(
            Modifier.fillMaxSize().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                tr(
                    "No salieron Shorts todavía. Revisa tu conexión y vuelve a entrar.",
                    "No Shorts yet. Check your connection and come back.",
                ),
                color = Color.White,
                fontSize = 14.sp,
            )
        }
        else -> {
            // One single native layer: YouTube's own Shorts page with
            // Guille's session, full area above SONIQRA navigation.
            // Its like/comment/share/title are the only buttons on
            // screen; our earlier overlay column duplicated them over
            // the native ones (double layer in his screenshot), so
            // nothing of ours is drawn over a Short anymore. The
            // native feed itself swipes to the next Short.
            val seed = shorts.getOrNull(
                SoniqraVideoState.shortsPage.value.coerceIn(0, shorts.lastIndex),
            ) ?: shorts.first()
            // Reserve the bottom strip for SONIQRA's floating
            // navigation in portrait, so YouTube's own title,
            // channel and buttons sit fully above it instead of
            // underneath it. Landscape uses the sidebar: no reserve.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val reserveBottom = if (maxHeight > maxWidth) 88.dp else 0.dp
                YouTubeWebPlayer(
                    videoEmbedId(seed),
                    Modifier.fillMaxSize().padding(bottom = reserveBottom),
                    shorts = true,
                    onShortsBack = { SoniqraYouTubeTabState.current = 0 },
                )
                // Controller labels only, and only while a gamepad is
                // connected; touch use keeps YouTube's buttons alone.
                dev.sfg.orchard.mobile.ui.components.GamepadHintBar(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = reserveBottom + 8.dp),
                    shorts = true,
                )
            }
        }
    }
    }
}

/**
 * Crear section. Honest limitation: the current session is a captured
 * cookie session for reading (SAPISIDHASH), with no OAuth upload token and
 * no resumable-upload flow, so SONIQRA cannot upload/publish/live-stream
 * itself yet. The options open the real YouTube creation pages instead of
 * pretending to upload.
 */
@Composable
private fun CreateSection() {
    val context = LocalContext.current
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    Column {
        Text(
            tr("Crear", "Create"),
            color = CanopyColors.Text,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Text(
            tr(
                "Subir y publicar todavía no se puede desde SONIQRA: tu sesión actual solo sirve para ver tu cuenta, no trae permiso de subida. Por ahora estas opciones abren YouTube para crear ahí; tu música y tus videos de aquí no se mueven.",
                "Uploading and publishing from SONIQRA is not possible yet: your current session only reads your account, it has no upload permission. For now these options open YouTube to create there; your music and videos here stay untouched.",
            ),
            color = CanopyColors.MutedStrong,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 14.dp),
        )
        listOf(
            tr("Subir un video", "Upload a video") to "https://www.youtube.com/upload",
            tr("Crear un Short", "Create a Short") to "https://www.youtube.com/upload",
            tr("Transmitir en vivo", "Go live") to "https://studio.youtube.com/",
            tr("Publicación", "Post") to "https://studio.youtube.com/",
        ).forEach { (label, url) ->
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .soniqraFocus(RoundedCornerShape(14.dp))
                    .clickable { open(url) }
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            ) {
                Text(label, color = CanopyColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** Cuenta: header, Ver canal, Historial and Biblioteca (liked / watch later). */
@Composable
private fun AccountSection(
    account: VideoAccount?,
    loading: Boolean,
    history: List<CatalogItem.Song>,
    liked: List<CatalogItem.Song>,
    watchLater: List<CatalogItem.Song>,
    playlists: List<CatalogItem.Collection> = emptyList(),
    openPlaylist: CatalogItem.Collection? = null,
    playlistVideos: List<CatalogItem.Song> = emptyList(),
    onOpenPlaylist: (CatalogItem.Collection) -> Unit = {},
    playingId: String?,
    onDownload: (CatalogItem.Song) -> Unit,
    onPlay: (CatalogItem.Song) -> Unit,
    onOpenOwnChannel: (VideoAccount) -> Unit,
) {
    Column {
        if (loading && account == null) {
            Text(
                tr("Cargando tu cuenta…", "Loading your account…"),
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            return@Column
        }
        if (account == null) {
            Text(
                tr(
                    "Inicia sesión para ver tu cuenta, historial y biblioteca.",
                    "Sign in to see your account, history and library.",
                ),
                color = CanopyColors.MutedStrong,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkTile(account.avatarUrl, account.name, Modifier.size(72.dp).clip(CircleShape), 999)
            Column(Modifier.padding(start = 14.dp)) {
                Text(
                    account.name.ifBlank { tr("Tu cuenta", "Your account") },
                    color = CanopyColors.Text,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (account.handle.isNotBlank()) {
                    Text(account.handle, color = CanopyColors.MutedStrong, fontSize = 13.sp)
                }
                if (account.channelId.isNotBlank()) {
                    Box(
                        Modifier.padding(top = 8.dp).clip(RoundedCornerShape(999.dp))
                            .background(LocalAccent.current)
                            .soniqraFocus(RoundedCornerShape(999.dp))
                            .clickable { onOpenOwnChannel(account) }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    ) {
                        Text(
                            tr("Ver canal", "View channel"),
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        AccountVideoSection(
            title = tr("Historial", "History"),
            videos = history,
            loading = loading,
            emptyText = tr(
                "No salió tu historial todavía.",
                "Your history did not load yet.",
            ),
            playingId = playingId,
            onDownload = onDownload,
            onPlay = onPlay,
        )
        Spacer(Modifier.height(22.dp))
        Text(
            tr("Biblioteca", "Library"),
            color = CanopyColors.Text,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        AccountVideoSection(
            title = tr("Videos que me gustan", "Liked videos"),
            videos = liked,
            loading = loading,
            emptyText = tr(
                "No salieron tus videos que te gustan todavía.",
                "Your liked videos did not load yet.",
            ),
            playingId = playingId,
            onDownload = onDownload,
            onPlay = onPlay,
        )
        Spacer(Modifier.height(22.dp))
        Text(
            tr("Playlists", "Playlists"),
            color = CanopyColors.Text,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        if (playlists.isEmpty()) {
            Text(
                if (loading) tr("Cargando…", "Loading…")
                else tr("No salieron tus playlists todavía.", "Your playlists did not load yet."),
                color = CanopyColors.MutedStrong, fontSize = 13.sp,
            )
        } else {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                playlists.forEach { pl ->
                    Column(
                        Modifier.width(168.dp).clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF14141C).copy(alpha = 0.88f))
                            .border(1.dp, LocalAccent.current.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .soniqraFocus(RoundedCornerShape(14.dp))
                            .clickable { onOpenPlaylist(pl) }
                            .padding(8.dp),
                    ) {
                        ArtworkTile(pl.artworkUrl, pl.title,
                            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)), 10)
                        Text(pl.title, color = CanopyColors.Text, fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp))
                        val count = pl.playlist.trackCount
                        if (count != null) Text(
                            tr("$count videos", "$count videos"),
                            color = CanopyColors.MutedStrong, fontSize = 12.sp,
                        )
                    }
                }
            }
            openPlaylist?.let { pl ->
                Spacer(Modifier.height(16.dp))
                AccountVideoSection(
                    title = pl.title,
                    videos = playlistVideos,
                    loading = loading || playlistVideos.isEmpty(),
                    emptyText = tr("Cargando videos de la playlist…", "Loading playlist videos…"),
                    playingId = playingId,
                    onDownload = onDownload,
                    onPlay = onPlay,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        AccountVideoSection(
            title = tr("Ver más tarde", "Watch later"),
            videos = watchLater,
            loading = loading,
            emptyText = tr(
                "No salió tu lista Ver más tarde todavía.",
                "Your Watch later list did not load yet.",
            ),
            playingId = playingId,
            onDownload = onDownload,
            onPlay = onPlay,
        )
    }
}

@Composable
private fun AccountVideoSection(
    title: String,
    videos: List<CatalogItem.Song>,
    loading: Boolean,
    emptyText: String,
    playingId: String?,
    onDownload: (CatalogItem.Song) -> Unit,
    onPlay: (CatalogItem.Song) -> Unit,
) {
    Text(
        title,
        color = CanopyColors.Text,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 17.sp,
        modifier = Modifier.padding(bottom = 10.dp),
    )
    when {
        loading && videos.isEmpty() -> Text(
            tr("Cargando…", "Loading…"),
            color = CanopyColors.MutedStrong,
            fontSize = 13.sp,
        )
        videos.isEmpty() -> Text(emptyText, color = CanopyColors.MutedStrong, fontSize = 13.sp)
        else -> VideoGrid(videos, playingId, onDownload = onDownload, onPlay = onPlay)
    }
}


/** Player window with title/channel, shown where the video was tapped. */
@Composable
private fun InlineVideoPlayer(item: CatalogItem.Song) {
    Column {
        NativeVideoPlayer(videoEmbedId(item))
        Text(
            item.title,
            color = CanopyColors.Text,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            listOf(item.track.artist, item.track.publishedText)
                .filter(String::isNotBlank).joinToString(" · "),
            color = CanopyColors.MutedStrong,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        VideoSocialBar(videoEmbedId(item))
    }
}

/**
 * Suscripciones like YouTube: "Mas relevantes" as one horizontal row that
 * scrolls sideways, then "Mas recientes" with the uploads newest first.
 * Cards carry duration and age only, never view counts.
 */
@Composable
private fun SubscriptionsSections(
    videos: List<CatalogItem.Song>,
    playingId: String?,
    playingFromRelevant: Boolean,
    onDownload: (CatalogItem.Song) -> Unit,
    onPlay: (CatalogItem.Song, Boolean) -> Unit,
) {
    val relevant = videos.filter { it.track.videoRelevant }
        .ifEmpty { videos.take(8) }
    val recent = videos.sortedBy { videoAgeMinutes(it.track.publishedText) }
    Column {
        if (relevant.isNotEmpty()) {
            Text(
                tr("Más relevantes", "Most relevant"),
                color = CanopyColors.Text,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            val playingRelevant = if (playingFromRelevant) {
                relevant.firstOrNull { videoEmbedId(it) == playingId }
            } else {
                null
            }
            if (playingRelevant != null) {
                InlineVideoPlayer(playingRelevant)
                Spacer(Modifier.height(12.dp))
            }
            Row(
                Modifier.horizontalScroll(SoniqraVideoState.relevantRowState),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                relevant.forEach { item ->
                    VideoCard(
                        item = item,
                        selected = videoEmbedId(item) == playingId && playingFromRelevant,
                        modifier = Modifier.width(260.dp),
                        onDownload = { onDownload(item) },
                    ) { onPlay(item, true) }
                }
            }
            Spacer(Modifier.height(22.dp))
        }
        Text(
            tr("Más recientes", "Most recent"),
            color = CanopyColors.Text,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        VideoGrid(
            recent,
            playingId,
            onDownload = onDownload,
            showPlayerInline = !playingFromRelevant,
        ) { onPlay(it, false) }
    }
}

/**
 * Age in minutes parsed from payload text ("hace 55 min", "hace 1 dia",
 * "4 hours ago") purely to order Mas recientes. The card always shows the
 * original text; unknown ages keep their feed order at the end.
 */
private fun videoAgeMinutes(publishedText: String): Long {
    val lower = publishedText.lowercase()
    val amount = Regex("[0-9]+").find(lower)?.value?.toLongOrNull()
        ?: return Long.MAX_VALUE
    val unitMinutes = when {
        "min" in lower -> 1L
        "hora" in lower || "hour" in lower -> 60L
        "día" in lower || "dia" in lower || "day" in lower -> 60L * 24
        "semana" in lower || "week" in lower -> 60L * 24 * 7
        "mes" in lower || "month" in lower -> 60L * 24 * 30
        "año" in lower || "ano" in lower || "year" in lower -> 60L * 24 * 365
        "segundo" in lower || "second" in lower -> 0L
        else -> return Long.MAX_VALUE
    }
    return amount * unitMinutes
}

@Composable
private fun VideoGrid(
    videos: List<CatalogItem.Song>,
    playingId: String?,
    onDownload: (CatalogItem.Song) -> Unit,
    showPlayerInline: Boolean = true,
    onPlay: (CatalogItem.Song) -> Unit,
) {
    // No animateContentSize on the whole grid: animating its layout
    // on every feed/player change made scroll fight the animation.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when { maxWidth >= 980.dp -> 5; maxWidth >= 680.dp -> 4; maxWidth >= 500.dp -> 3; else -> 1 }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            videos.chunked(columns).forEachIndexed { rowIndex, rowItems ->
              key(rowIndex.toString() + "_" + (rowItems.firstOrNull()?.let { videoEmbedId(it) } ?: "row")) {
                // The player opens right above the tapped video, in place:
                // nothing above it moves, so the scroll position stays.
                val playingHere = if (showPlayerInline) {
                    rowItems.firstOrNull { videoEmbedId(it) == playingId }
                } else {
                    null
                }
                if (playingHere != null) InlineVideoPlayer(playingHere)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowItems.forEach { item ->
                        VideoCard(
                            item = item,
                            selected = videoEmbedId(item) == playingId,
                            modifier = Modifier.weight(1f),
                            onDownload = { onDownload(item) },
                        ) { onPlay(item) }
                    }
                    repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
              }
            }
        }
    }
}

@Composable
private fun VideoCard(
    item: CatalogItem.Song,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onDownload: () -> Unit = {},
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF12121A).copy(alpha = 0.86f))
            .border(1.dp, LocalAccent.current.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .then(
                if (selected) Modifier.border(2.dp, LocalAccent.current, RoundedCornerShape(14.dp))
                else Modifier
            )
            .soniqraFocus(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            ArtworkTile(item.artworkUrl, item.title, Modifier.fillMaxSize(), 12, pixels = 480)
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
            if (item.track.durationText.isNotBlank()) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        item.track.durationText,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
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
        if (item.track.publishedText.isNotBlank()) {
            Text(
                item.track.publishedText,
                color = CanopyColors.MutedStrong,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.padding(top = 6.dp).clip(RoundedCornerShape(999.dp))
                .background(LocalAccent.current)
                .soniqraFocus(RoundedCornerShape(999.dp))
                .clickable(onClick = onDownload)
                .padding(horizontal = 11.dp, vertical = 6.dp),
        ) { Text("⬇ Descargar", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
    }
}

/**
 * Native playback inside SONIQRA: direct picture and soundtrack streams
 * from the InnerTube player clients (see DirectVideoResolver), merged in
 * ExoPlayer. The YouTube embed is only a fallback the user can ask for,
 * because embeds answer many normal videos with error 152 ("video no
 * disponible") even when the video itself plays fine. Heights are tried
 * in order (720p, 360p, 1080p); if none works the user gets a clear
 * message, never YouTube's error page.
 */
/**
 * The one native player, held outside the composition for the same
 * reason as [SoniqraVideoState]: rotating or entering fullscreen swaps
 * portrait/landscape compositions, and a player remembered inside
 * either one was released and rebuilt from 00:00. This session keeps
 * the player, its candidates, attempt, fullscreen flag and position;
 * leaving a composition only pauses, coming back resumes in place.
 * A different video replaces the session.
 */
internal object SoniqraPlayerState {
    var player: androidx.media3.exoplayer.ExoPlayer? = null
    var videoId: String? = null
    var sourceKey: String? = null
    var savedPositionMs: Long = 0
    var wasPlaying: Boolean = true
    val candidates =
        mutableStateOf<List<dev.sfg.orchard.mobile.playback.VideoStreams>?>(null)
    val attempt = mutableStateOf(0)
    val failed = mutableStateOf(false)
    val showEmbed = mutableStateOf(false)
    val fullscreen = mutableStateOf(false)
    val retryTick = mutableStateOf(0)
    /** User asked for native again after the web player took over. */
    val forceNative = mutableStateOf(false)
    /** 0 = Auto; otherwise the height the user picked. */
    val quality = mutableStateOf(0)
    /** Last failure detail, shown small on the failure screen. */
    val diagnostic = mutableStateOf("")

    fun resetFor(id: String) {
        if (videoId == id) return
        videoId = id
        sourceKey = null
        savedPositionMs = 0
        wasPlaying = true
        candidates.value = null
        attempt.value = 0
        failed.value = false
        showEmbed.value = false
        fullscreen.value = false
        quality.value = 0
        diagnostic.value = ""
        forceNative.value = false
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun NativeVideoPlayer(
    videoId: String,
    modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    loop: Boolean = false,
    showControls: Boolean = true,
    fillCrop: Boolean = false,
) {
    val resolver = LocalVideoResolver.current
    val context = LocalContext.current
    val session = SoniqraPlayerState
    session.resetFor(videoId)
    var candidates by session.candidates
    var attempt by session.attempt
    var failed by session.failed
    var showEmbed by session.showEmbed
    var fullscreen by session.fullscreen
    val prefs = remember {
        context.getSharedPreferences("soniqra_video", android.content.Context.MODE_PRIVATE)
    }
    // SONIQRA's own player first (20052, Guille's list): direct
    // streams in ExoPlayer with SONIQRA controls, inside the app and
    // able to keep playing in background / PiP. The YouTube web page
    // is only the automatic fallback when no direct source works
    // (empty candidates, error, watchdog below), never the front door.
    val webDirect = false
    LaunchedEffect(videoId, webDirect) {
        if (webDirect) {
            showEmbed = true
            return@LaunchedEffect
        }
        if (candidates != null) return@LaunchedEffect
        if (resolver == null) {
            session.diagnostic.value = "sin resolver"
            showEmbed = true
            return@LaunchedEffect
        }
        val resolved = runCatching { resolver(videoId) }.getOrDefault(emptyList())
        candidates = resolved
        if (resolved.isEmpty()) {
            // No native source at all: the YouTube web player takes
            // over by itself, no button press needed.
            session.diagnostic.value = "sin fuentes nativas"
            if (!loop) prefs.edit().putBoolean("native_broken", true).apply()
            showEmbed = true
        }
    }

    val player = remember(videoId) {
        val existing = session.player
        if (existing != null) {
            existing
        } else {
            androidx.media3.exoplayer.ExoPlayer.Builder(
                context.applicationContext,
            ).build().also { session.player = it }
        }.apply {
            // Keep the network/CPU awake so background audio does not
            // die with the screen off or the app minimised (20052).
            runCatching {
                setWakeMode(androidx.media3.common.C.WAKE_MODE_NETWORK)
            }
            repeatMode = if (loop) {
                androidx.media3.common.Player.REPEAT_MODE_ONE
            } else {
                androidx.media3.common.Player.REPEAT_MODE_OFF
            }
        }
    }
    // Rotation/fullscreen dispose this composition and compose the
    // other orientation's; leaving the space or minimising disposes
    // it too. Never release and never pause here (20052): playback
    // continues in background / PiP, and the incoming composition
    // finds the same player at the same position. Pausing is the
    // user's button, or the web fallback taking over (below).
    DisposableEffect(player) {
        onDispose {
            session.savedPositionMs = player.currentPosition
            session.wasPlaying = player.playWhenReady
        }
    }
    LaunchedEffect(showEmbed) {
        if (showEmbed) player.pause()
    }
    // Background playback (20055): a foreground service keeps the
    // process (and the sound) alive minimised / screen off / PiP
    // closed, instead of Android killing a bare ExoPlayer.
    LaunchedEffect(player) {
        while (true) {
            val active = (player.playWhenReady &&
                player.playbackState != androidx.media3.common.Player.STATE_ENDED &&
                !showEmbed) ||
                // Web fallback also needs the foreground service, or
                // Android kills the sound when switching apps (20061).
                (showEmbed && SoniqraVideoState.playingId.value != null)
            dev.sfg.orchard.mobile.playback.SoniqraVideoService
                .setActive(context, active)
            kotlinx.coroutines.delay(1000)
        }
    }
    // SONIQRA's own controls state, polled from the player.
    var uiPositionMs by remember(videoId) { mutableStateOf(0L) }
    var uiDurationMs by remember(videoId) { mutableStateOf(0L) }
    var uiPlaying by remember(videoId) { mutableStateOf(true) }
    LaunchedEffect(player) {
        while (true) {
            uiPositionMs = player.currentPosition.coerceAtLeast(0)
            uiDurationMs = player.duration.takeIf { it > 0 } ?: 0L
            uiPlaying = player.isPlaying || player.playWhenReady
            kotlinx.coroutines.delay(400)
        }
    }
    // Walk every candidate (muxed first, then adaptive per client/height)
    // before showing an error. Errors from a source already replaced are
    // ignored by identity, so one bad source cannot cascade through the
    // whole list in a single frame.
    val streams = candidates?.getOrNull(attempt)
    DisposableEffect(player, streams) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == androidx.media3.common.Player.STATE_READY && !loop) {
                    prefs.edit().putBoolean("native_broken", false).apply()
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val list = candidates ?: return
                if (list.getOrNull(attempt) !== streams) return
                session.diagnostic.value =
                    "${streams?.source.orEmpty()} ${error.errorCodeName}"
                if (attempt < minOf(list.lastIndex, if (loop) list.lastIndex else 2)) attempt++ else {
                    if (!loop) prefs.edit().putBoolean("native_broken", true).apply()
                    showEmbed = true
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(streams, session.retryTick.value) {
        val current = streams ?: return@LaunchedEffect
        val key = "$videoId#$attempt#${current.picture.url}#${current.sound.url}"
        if (session.sourceKey == key) {
            // Same source already loaded (rotation/fullscreen recompose):
            // keep position, just resume if it was playing.
            if (session.wasPlaying && !failed) player.playWhenReady = true
            return@LaunchedEffect
        }
        session.sourceKey = key
        player.stop()
        player.clearMediaItems()
        player.setMediaSource(mergedVideoSource(context, current))
        player.prepare()
        if (session.savedPositionMs > 500) {
            player.seekTo(session.savedPositionMs)
        }
        player.playWhenReady = true
        // Watchdog: a source stuck buffering at 00:00 on mobile data is
        // a dead source, move to the next candidate instead of hanging.
        kotlinx.coroutines.delay(if (loop) 6_000 else 4_000)
        val list = candidates ?: return@LaunchedEffect
        if (list.getOrNull(attempt) === current &&
            player.currentPosition < 500 &&
            player.playbackState != androidx.media3.common.Player.STATE_READY
        ) {
            session.diagnostic.value = "${current.source} sin cargar"
            if (attempt < minOf(list.lastIndex, if (loop) list.lastIndex else 2)) attempt++ else {
                    if (!loop) prefs.edit().putBoolean("native_broken", true).apply()
                    showEmbed = true
                }
        }
    }

    FullscreenVideoEffect(fullscreen && showControls) { fullscreen = false }
    if (fullscreen && showControls && streams != null && !failed && !showEmbed) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { fullscreen = false },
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
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            artworkDisplayMode =
                                androidx.media3.ui.PlayerView.ARTWORK_DISPLAY_MODE_OFF
                        }
                    },
                    update = { view -> view.player = player },
                )
                Box(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(18.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .soniqraFocus(CircleShape)
                        .clickable { fullscreen = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.FullscreenExit,
                        contentDescription = tr(
                            "Salir de pantalla completa", "Exit full screen",
                        ),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
    }

    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black)
            .onGloballyPositioned { c -> val b=c.boundsInWindow(); SoniqraVideoState.pipBounds=android.graphics.Rect(b.left.toInt(),b.top.toInt(),b.right.toInt(),b.bottom.toInt()) },
        contentAlignment = Alignment.Center,
    ) {
        when {
            showEmbed -> Box(Modifier.fillMaxSize()) {
                YouTubeWebPlayer(videoId, Modifier.fillMaxSize(), shorts = loop)
                // Discreet native retry, no text or diagnostic over video.
                if (!loop) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(8.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f))
                            .soniqraFocus(CircleShape)
                            .clickable {
                                session.forceNative.value = true
                                showEmbed = false
                                failed = false
                                attempt = 0
                                candidates = null
                                session.sourceKey = null
                                session.savedPositionMs = 0
                                session.retryTick.value++
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = tr(
                                "Reintentar reproductor nativo", "Retry native player",
                            ),
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            failed -> Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    tr(
                        "Este video no se pudo reproducir aquí. Puede que YouTube no lo deje ver fuera de su app.",
                        "This video could not play here. YouTube may not allow it outside its app.",
                    ),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (session.diagnostic.value.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        session.diagnostic.value,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(LocalAccent.current)
                            .soniqraFocus(RoundedCornerShape(999.dp))
                            .clickable {
                                failed = false
                                showEmbed = false
                                attempt = 0
                                session.sourceKey = null
                                session.savedPositionMs = 0
                                session.retryTick.value++
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            tr("Reintentar", "Retry"),
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                        )
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .soniqraFocus(RoundedCornerShape(999.dp))
                            .clickable { showEmbed = true }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            tr("Reproductor de YouTube", "YouTube player"),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
            streams == null -> Text(
                tr("Cargando video…", "Loading video…"),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            fullscreen && showControls -> {
                // The fullscreen dialog owns the only PlayerView; the
                // inline slot stays black instead of stealing the
                // surface back. Same player, same position.
                Box(Modifier.fillMaxSize().background(Color.Black))
            }
            else -> {
                AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            androidx.media3.ui.PlayerView(ctx).apply {
                                this.player = player
                                // SONIQRA's own controls below replace
                                // Media3's controller (20052): one set
                                // of buttons, in the app's style.
                                useController = false
                                resizeMode = if (fillCrop) {
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                setBackgroundColor(android.graphics.Color.BLACK)
                                setShutterBackgroundColor(android.graphics.Color.BLACK)
                                artworkDisplayMode =
                                    androidx.media3.ui.PlayerView.ARTWORK_DISPLAY_MODE_OFF
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            artworkDisplayMode =
                                androidx.media3.ui.PlayerView.ARTWORK_DISPLAY_MODE_OFF
                            }
                        },
                        update = { view -> view.player = player },
                    )
                if (showControls) {
                    QualitySelector(
                        candidates = candidates.orEmpty(),
                        currentHeight = streams?.height ?: 0,
                        selected = session.quality.value,
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                    ) { height ->
                        session.quality.value = height
                        val list = candidates.orEmpty()
                        val index = if (height == 0) {
                            0
                        } else {
                            list.indexOfFirst { it.height == height }
                                .takeIf { it >= 0 }
                                ?: list.withIndex()
                                    .filter { it.value.height < height }
                                    .maxByOrNull { it.value.height }?.index
                                ?: list.withIndex()
                                    .minByOrNull { it.value.height }?.index
                                ?: 0
                        }
                        if (index != attempt) {
                            session.savedPositionMs = player.currentPosition
                            session.sourceKey = null
                            attempt = index
                        }
                    }
                    // SONIQRA controls: -10 s, play/pause, +10 s,
                    // times and a tap-to-seek progress bar.
                    Column(
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        var barWidthPx by remember { mutableStateOf(1) }
                        val fraction = if (uiDurationMs > 0) {
                            (uiPositionMs.toFloat() / uiDurationMs).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        Box(
                            Modifier.fillMaxWidth().height(18.dp)
                                .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                                .pointerInput(uiDurationMs) {
                                    detectTapGestures { offset ->
                                        if (uiDurationMs > 0) {
                                            val target = (offset.x / barWidthPx *
                                                uiDurationMs).toLong()
                                            player.seekTo(
                                                target.coerceIn(0, uiDurationMs),
                                            )
                                            uiPositionMs = target
                                        }
                                    }
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                Modifier.fillMaxWidth().height(4.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.30f)),
                            )
                            Box(
                                Modifier.fillMaxWidth(fraction).height(4.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(LocalAccent.current),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            fun fmt(ms: Long): String {
                                val total = (ms / 1000).coerceAtLeast(0)
                                return "%d:%02d".format(total / 60, total % 60)
                            }
                            Box(
                                Modifier.clip(RoundedCornerShape(999.dp))
                                    .soniqraFocus(RoundedCornerShape(999.dp))
                                    .clickable {
                                        player.seekTo(
                                            (player.currentPosition - 10_000)
                                                .coerceAtLeast(0),
                                        )
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    "-10s", color = Color.White,
                                    fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                                )
                            }
                            Box(
                                Modifier.size(42.dp).clip(CircleShape)
                                    .background(LocalAccent.current)
                                    .soniqraFocus(CircleShape)
                                    .clickable {
                                        if (player.playWhenReady) {
                                            player.pause()
                                            session.wasPlaying = false
                                        } else {
                                            player.play()
                                            session.wasPlaying = true
                                        }
                                        uiPlaying = player.playWhenReady
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (uiPlaying) Icons.Rounded.Pause
                                    else Icons.Rounded.PlayArrow,
                                    contentDescription = tr(
                                        if (uiPlaying) "Pausar" else "Reproducir",
                                        if (uiPlaying) "Pause" else "Play",
                                    ),
                                    tint = Color.Black,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Box(
                                Modifier.clip(RoundedCornerShape(999.dp))
                                    .soniqraFocus(RoundedCornerShape(999.dp))
                                    .clickable {
                                        val dur = player.duration
                                        val target = player.currentPosition + 10_000
                                        player.seekTo(
                                            if (dur > 0) minOf(target, dur) else target,
                                        )
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    "+10s", color = Color.White,
                                    fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                                )
                            }
                            Text(
                                fmt(uiPositionMs) + " / " + fmt(uiDurationMs),
                                color = Color.White, fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Box(
                        Modifier.align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 64.dp)
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .soniqraFocus(CircleShape)
                            .clickable { fullscreen = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Fullscreen,
                            contentDescription = tr(
                                "Pantalla completa", "Full screen",
                            ),
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }
}

/** System PiP surface (20057): ONLY the video, full-bleed. Before,
 * the whole activity (island, gamepad hints, feed) shrank into the
 * PiP window and the video was a black speck / invisible. */
@Composable
internal fun SoniqraPipSurface(
    onResolveVideo: (suspend (String) -> List<dev.sfg.orchard.mobile.playback.VideoStreams>)?,
) {
    val playingId by SoniqraVideoState.playingId
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val id = playingId
        if (id != null) {
            CompositionLocalProvider(LocalVideoResolver provides onResolveVideo) {
                NativeVideoPlayer(
                    id,
                    modifier = Modifier.fillMaxSize(),
                    showControls = false,
                )
            }
        }
    }
}

/** Floating PiP window inside SONIQRA (20055): shown when Guille
 *  leaves the video's category/route; tap expands back to its tab,
 *  X pauses and closes. Same player/session, no restart. */
@Composable
internal fun SoniqraFloatingVideo(
    onResolveVideo: (suspend (String) -> List<dev.sfg.orchard.mobile.playback.VideoStreams>)?,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playingId = SoniqraVideoState.playingId.value ?: return
    if (!SoniqraVideoState.floating.value) return
    CompositionLocalProvider(LocalVideoResolver provides onResolveVideo) {
        Box(
            modifier
                .width(248.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black)
                .border(1.dp, LocalAccent.current.copy(alpha = 0.6f), RoundedCornerShape(14.dp)),
        ) {
            NativeVideoPlayer(
                playingId,
                Modifier.fillMaxSize(),
                showControls = false,
            )
            Box(
                Modifier.fillMaxSize().clickable { onExpand() },
            )
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable {
                        SoniqraPlayerState.player?.pause()
                        SoniqraPlayerState.wasPlaying = false
                        SoniqraVideoState.floating.value = false
                        SoniqraVideoState.playingId.value = null
                        SoniqraVideoState.webPlaying.value = false
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** Auto / 144p..1080p picker over the heights this video really has. */
@Composable
private fun QualitySelector(
    candidates: List<dev.sfg.orchard.mobile.playback.VideoStreams>,
    currentHeight: Int,
    selected: Int,
    modifier: Modifier = Modifier,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val heights = (candidates.flatMap { it.heights } + candidates.map { it.height })
        .distinct().filter { it in 144..1080 }.sortedDescending()
    if (heights.size < 2) return
    Column(modifier, horizontalAlignment = Alignment.End) {
        Box(
            Modifier.clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .soniqraFocus(RoundedCornerShape(999.dp))
                .clickable { open = !open }
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text(
                if (selected == 0) {
                    tr("Auto", "Auto") + if (currentHeight > 0) " ${currentHeight}p" else ""
                } else {
                    "${selected}p"
                },
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        if (open) {
            Spacer(Modifier.height(6.dp))
            Column(
                Modifier.clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.85f))
                    .padding(6.dp),
            ) {
                for (height in listOf(0) + heights) {
                    Box(
                        Modifier.clip(RoundedCornerShape(10.dp))
                            .background(
                                if (height == selected) {
                                    Color.White.copy(alpha = 0.18f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .soniqraFocus(RoundedCornerShape(10.dp))
                            .clickable {
                                open = false
                                onPick(height)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            if (height == 0) tr("Auto", "Auto") else "${height}p",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

/** Picture + soundtrack as one source, with the resolver's own headers. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun mergedVideoSource(
    context: android.content.Context,
    streams: dev.sfg.orchard.mobile.playback.VideoStreams,
): androidx.media3.exoplayer.source.MediaSource {
    fun part(stream: dev.sfg.orchard.mobile.playback.ResolvedStream) =
        androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(
            androidx.media3.datasource.ResolvingDataSource.Factory(
                androidx.media3.datasource.DefaultDataSource.Factory(
                    context,
                    androidx.media3.datasource.DefaultHttpDataSource.Factory()
                        .setDefaultRequestProperties(stream.requestHeaders)
                        .setUserAgent(stream.userAgent)
                        .setAllowCrossProtocolRedirects(true)
                        .setConnectTimeoutMs(15_000)
                        .setReadTimeoutMs(20_000),
                ),
            ) { spec ->
                // Bounded chunks: verified live, googlevideo answers an
                // open-ended or whole-file range with 403 and only serves
                // sequential bounded ranges (8 MB chunks answer 206).
                val remaining = if (stream.contentLength > spec.position) {
                    stream.contentLength - spec.position
                } else {
                    CHUNK_BYTES
                }
                val wanted = if (spec.length == androidx.media3.common.C.LENGTH_UNSET.toLong()) {
                    remaining
                } else {
                    minOf(spec.length, remaining)
                }
                spec.subrange(0, minOf(wanted, CHUNK_BYTES))
            },
        ).createMediaSource(
            androidx.media3.common.MediaItem.fromUri(stream.url),
        )
    // Muxed answer: picture and sound are the same file, play it once.
    if (streams.picture.url == streams.sound.url) return part(streams.picture)
    return androidx.media3.exoplayer.source.MergingMediaSource(
        true,
        true,
        part(streams.picture),
        part(streams.sound),
    )
}

private const val CHUNK_BYTES = 8L * 1024 * 1024


/**
 * SONIQRA's own keyboard, navigable with the gamepad (D-pad moves, A types,
 * B closes from OrchardApp) and touch. Replaces the system keyboard in
 * video search, which trapped controller focus.
 */
@Composable
internal fun SoniqraInternalKeyboard(
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
) {
    var numbers by remember { mutableStateOf(false) }
    var upper by remember { mutableStateOf(false) }
    val firstKey = remember { androidx.compose.ui.focus.FocusRequester() }
    // Focus lands on the first key as soon as the sheet is up; retry
    // briefly because the dialog window needs a frame to attach.
    LaunchedEffect(Unit) {
        repeat(6) {
            if (runCatching { firstKey.requestFocus() }.isSuccess) return@LaunchedEffect
            kotlinx.coroutines.delay(80)
        }
    }
    val rows = if (numbers) {
        listOf("1234567890", "-/:;()$&@\"", ".,?!'¿¡%+=")
    } else {
        listOf("qwertyuiop", "asdfghjklñ", "zxcvbnm")
    }
    @Composable
    fun androidx.compose.foundation.layout.RowScope.Key(label: String, weight: Float = 1f, accent: Boolean = false, first: Boolean = false, action: () -> Unit) {
        Box(
            modifier = Modifier.weight(weight).height(48.dp)
                .then(if (first) Modifier.focusRequester(firstKey) else Modifier)
                .clip(RoundedCornerShape(10.dp))
                .background(if (accent) LocalAccent.current else Color.White.copy(alpha = 0.10f))
                .soniqraFocus(RoundedCornerShape(10.dp))
                .onPreviewKeyEvent { event ->
                    // Gamepad A types the focused key (clickable alone
                    // only answers Enter/centre on some controllers).
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.ButtonA ||
                            event.key == Key.DirectionCenter ||
                            event.key == Key.Enter)
                    ) {
                        action(); true
                    } else {
                        false
                    }
                }
                .clickable { action() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = if (accent) Color.Black else CanopyColors.Text,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
            )
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .border(1.dp, LocalAccent.current.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (rowIndex == 2 && !numbers) {
                    Key(if (upper) "⇪" else "⇧", weight = 1.4f) { upper = !upper }
                }
                row.forEachIndexed { index, ch ->
                    val label = if (upper && !numbers) ch.uppercase() else ch.toString()
                    Key(label, first = rowIndex == 0 && index == 0) { onKey(label) }
                }
                if (rowIndex == 2) {
                    Key("⌫", weight = 1.4f) { onBackspace() }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key(if (numbers) "ABC" else "123", weight = 1.4f) { numbers = !numbers }
            Key(tr("Espacio", "Space"), weight = 4f) { onKey(" ") }
            Key("⌫", weight = 1.2f) { onBackspace() }
            Key(tr("Buscar", "Search"), weight = 1.8f, accent = true) { onSearch() }
            Key(tr("Cerrar", "Close"), weight = 1.5f) { onClose() }
        }
    }
}

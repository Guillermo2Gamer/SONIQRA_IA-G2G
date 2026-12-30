package dev.sfg.orchard.mobile.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
    val libraryLoading = mutableStateOf(false)
    val openChannel = mutableStateOf<CatalogItem.Performer?>(null)
    val channelVideos = mutableStateOf<List<CatalogItem.Song>>(emptyList())
    val channelLoading = mutableStateOf(false)
    val playingId = mutableStateOf<String?>(null)
    val playingFromRelevant = mutableStateOf(false)
    val downloadFor = mutableStateOf<CatalogItem.Song?>(null)
    val lastTab = mutableStateOf(-1)
}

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
    var libraryLoading by SoniqraVideoState.libraryLoading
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(tr("Buscar canales o videos", "Search channels or videos"), color = CanopyColors.MutedStrong) },
                singleLine = true,
                modifier = Modifier.weight(1f),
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
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(LocalAccent.current)
                    .soniqraFocus(RoundedCornerShape(999.dp))
                    .clickable { runSearch(query) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) { Text(if (searching) "…" else tr("Buscar", "Search"), color = Color.Black, fontWeight = FontWeight.Bold) }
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
                videos = subscriptionVideos,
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
            .background(Color(0xFF17171C)).padding(16.dp),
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
 * Immersive Shorts, like YouTube in both orientations: the 9:16 video fills
 * the useful area (full width in portrait, full height in landscape, never
 * cropped), the blurred thumbnail fills whatever is left, title/channel sit
 * at the bottom over a gradient and actions run down the right side.
 * Swipe up/down for the next Short. No header, search or hint text here.
 */
@Composable
private fun ShortsFeed(
    shorts: List<CatalogItem.Song>,
    loading: Boolean,
    onDownload: (CatalogItem.Song) -> Unit,
) {
    var commentsFor by remember { mutableStateOf<CatalogItem.Song?>(null) }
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
            val pagerState = androidx.compose.foundation.pager.rememberPagerState(
                initialPage = SoniqraVideoState.shortsPage.value
                    .coerceIn(0, (shorts.size - 1).coerceAtLeast(0)),
            ) { shorts.size }
            LaunchedEffect(pagerState) {
                androidx.compose.runtime.snapshotFlow { pagerState.currentPage }
                    .collect { SoniqraVideoState.shortsPage.value = it }
            }
            val prefetchResolver = LocalVideoResolver.current
            LaunchedEffect(pagerState.currentPage, shorts) {
                val resolver = prefetchResolver ?: return@LaunchedEffect
                for (ahead in 1..2) {
                    val next = shorts.getOrNull(pagerState.currentPage + ahead)
                        ?: continue
                    launch(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { resolver(videoEmbedId(next)) }
                    }
                }
            }
            androidx.compose.foundation.pager.VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().background(Color.Black),
            ) { page ->
                val item = shorts[page]
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Blurred thumbnail behind everything, so the area the
                    // 9:16 video does not cover is never a dead black box.
                    ArtworkTile(
                        item.artworkUrl,
                        item.title,
                        Modifier.fillMaxSize().blur(28.dp),
                        0,
                        pixels = 360,
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                    // Largest 9:16 box that fits: portrait fills the width,
                    // landscape fills the height and centers, sidebar and
                    // navigation stay outside this area.
                    // Portrait navigation floats over the content, so the
                    // useful area ends above it; landscape has the sidebar
                    // on the side and the full height is useful.
                    // Portrait fills the whole area down to the
                    // navigation (the player crops to fill, like
                    // YouTube); landscape centers the 9:16 column.
                    val portrait = maxWidth <= maxHeight
                    val videoWidth = if (portrait) maxWidth else minOf(maxWidth, maxHeight * 9 / 16)
                    val videoHeight = if (portrait) maxHeight else videoWidth * 16 / 9
                    Box(
                        Modifier.size(width = videoWidth, height = videoHeight)
                            .align(Alignment.Center),
                    ) {
                        if (page == pagerState.currentPage) {
                            NativeVideoPlayer(
                                videoEmbedId(item),
                                Modifier.fillMaxSize(),
                                loop = true,
                                showControls = false,
                                fillCrop = true,
                            )
                        } else {
                            ArtworkTile(item.artworkUrl, item.title, Modifier.fillMaxSize(), 0, pixels = 720)
                        }
                        // Bottom gradient so title/channel read over any frame.
                        Box(
                            Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(0.32f)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                                    ),
                                ),
                        )
                        Column(
                            Modifier.align(Alignment.BottomStart)
                                .padding(start = 14.dp, end = 84.dp, bottom = 92.dp),
                        ) {
                            if (item.track.artist.isNotBlank()) {
                                Text(
                                    item.track.artist,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            Text(
                                item.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        // Actions down the right side, clear of the title.
                        Column(
                            Modifier.align(Alignment.BottomEnd)
                                .padding(end = 12.dp, bottom = 92.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ShortsLikeButton(videoEmbedId(item))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier.size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f))
                                        .soniqraFocus(CircleShape)
                                        .clickable { commentsFor = item },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.ChatBubbleOutline,
                                        contentDescription = tr("Comentarios", "Comments"),
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Text(
                                    tr("Comentarios", "Comments"),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Box(
                                Modifier.size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .soniqraFocus(CircleShape)
                                    .clickable { onDownload(item) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "⬇",
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Text(
                                tr("Descargar", "Download"),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
    commentsFor?.let { target ->
        Box(
            Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 86.dp),
        ) {
            CommentsPanel(videoEmbedId(target)) { commentsFor = null }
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
    BoxWithConstraints(Modifier.fillMaxWidth().animateContentSize(
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = 0.9f, stiffness = 380f,
        ),
    )) {
        val columns = if (maxWidth >= 720.dp) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            videos.chunked(columns).forEach { rowItems ->
                // The player opens right above the tapped video, in place:
                // nothing above it moves, so the scroll position stays.
                val playingHere = if (showPlayerInline) {
                    rowItems.firstOrNull { videoEmbedId(it) == playingId }
                } else {
                    null
                }
                if (playingHere != null) InlineVideoPlayer(playingHere)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
            .then(
                if (selected) Modifier.border(2.dp, LocalAccent.current, RoundedCornerShape(14.dp))
                else Modifier
            )
            .soniqraFocus(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            ArtworkTile(item.artworkUrl, item.title, Modifier.fillMaxSize(), 12, pixels = 720)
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
                .padding(horizontal = 14.dp, vertical = 8.dp),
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

    LaunchedEffect(videoId) {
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
            repeatMode = if (loop) {
                androidx.media3.common.Player.REPEAT_MODE_ONE
            } else {
                androidx.media3.common.Player.REPEAT_MODE_OFF
            }
        }
    }
    // Rotation/fullscreen dispose this composition and compose the other
    // orientation's: pause and remember, never release. The incoming
    // composition resumes the same player at the same position.
    DisposableEffect(player) {
        onDispose {
            session.savedPositionMs = player.currentPosition
            session.wasPlaying = player.playWhenReady
            player.pause()
        }
    }
    // Walk every candidate (muxed first, then adaptive per client/height)
    // before showing an error. Errors from a source already replaced are
    // ignored by identity, so one bad source cannot cascade through the
    // whole list in a single frame.
    val streams = candidates?.getOrNull(attempt)
    DisposableEffect(player, streams) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val list = candidates ?: return
                if (list.getOrNull(attempt) !== streams) return
                session.diagnostic.value =
                    "${streams?.source.orEmpty()} ${error.errorCodeName}"
                if (attempt < list.lastIndex) attempt++ else showEmbed = true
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
        kotlinx.coroutines.delay(6_000)
        val list = candidates ?: return@LaunchedEffect
        if (list.getOrNull(attempt) === current &&
            player.currentPosition < 500 &&
            player.playbackState != androidx.media3.common.Player.STATE_READY
        ) {
            session.diagnostic.value = "${current.source} sin cargar en 6 s"
            if (attempt < list.lastIndex) attempt++ else showEmbed = true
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
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when {
            showEmbed -> Box(Modifier.fillMaxSize()) {
                YouTubeWebPlayer(videoId, Modifier.fillMaxSize(), shorts = loop)
                Row(
                    Modifier.align(Alignment.TopStart).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .soniqraFocus(RoundedCornerShape(999.dp))
                            .clickable {
                                showEmbed = false
                                failed = false
                                attempt = 0
                                session.sourceKey = null
                                session.savedPositionMs = 0
                                session.retryTick.value++
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            tr("Reintentar nativo", "Retry native"),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (session.diagnostic.value.isNotBlank()) {
                        Text(
                            session.diagnostic.value,
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 11.sp,
                            maxLines = 1,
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
                                useController = showControls
                                resizeMode = if (fillCrop) {
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                setBackgroundColor(android.graphics.Color.BLACK)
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
                    Box(
                        Modifier.align(Alignment.BottomEnd)
                            .padding(10.dp)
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeWebPlayer(
    videoId: String,
    modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    shorts: Boolean = false,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var customView by remember { mutableStateOf<android.view.View?>(null) }
    var customCallback by remember {
        mutableStateOf<android.webkit.WebChromeClient.CustomViewCallback?>(null)
    }
    DisposableEffect(Unit) {
        onDispose {
            customCallback?.onCustomViewHidden()
            webView?.let {
                it.loadUrl("about:blank")
                it.destroy()
            }
            webView = null
        }
    }
    if (customView != null) {
        // Real fullscreen from the web player: its own surface in a
        // full-screen dialog, back/exit returns to the same page.
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { customCallback?.onCustomViewHidden() },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { customView!! },
                )
            }
        }
    }
    Box(
        modifier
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
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    // Plain Chrome mobile agent: the default WebView
                    // agent carries "; wv" and YouTube serves it a
                    // degraded player.
                    settings.userAgentString = CHROME_MOBILE_UA
                    // The login WebView already stored this account's
                    // YouTube cookies here, so the watch page opens
                    // signed in, with its language and recommendations.
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = WebViewClient()
                    webChromeClient = object : WebChromeClient() {
                        override fun onShowCustomView(
                            view: android.view.View?,
                            callback: CustomViewCallback?,
                        ) {
                            customView = view
                            customCallback = callback
                        }

                        override fun onHideCustomView() {
                            customView = null
                            customCallback = null
                        }
                    }
                    setBackgroundColor(android.graphics.Color.BLACK)
                    webView = this
                    tag = videoId
                    loadWatchPage(videoId, shorts)
                }
            },
            update = { view ->
                if (view.tag != videoId) {
                    view.tag = videoId
                    view.loadWatchPage(videoId, shorts)
                }
            },
        )
    }
}

private const val CHROME_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/**
 * The real mobile watch page inside SONIQRA, not the embed: embeds
 * answer many normal videos with error 152, the watch page plays them
 * with the account session and its own fullscreen control.
 */
private fun WebView.loadWatchPage(videoId: String, shorts: Boolean) {
    val path = if (shorts) "shorts/$videoId" else "watch?v=$videoId"
    loadUrl(
        "https://m.youtube.com/$path?hl=es-419&gl=MX&autoplay=1",
        mapOf("Accept-Language" to "es-419,es;q=0.9"),
    )
}

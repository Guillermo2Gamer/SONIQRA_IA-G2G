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

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.sfg.orchard.mobile.model.LoadState
import dev.sfg.orchard.mobile.model.LibraryFilter
import dev.sfg.orchard.mobile.model.PlaybackTarget
import androidx.compose.ui.graphics.Color
import dev.sfg.orchard.mobile.ui.components.ArtworkBackdrop
import dev.sfg.orchard.mobile.ui.components.CanopyReadout
import dev.sfg.orchard.mobile.ui.components.OrchardDock
import dev.sfg.orchard.mobile.ui.components.rememberDockCollapse
import dev.sfg.orchard.mobile.ui.components.SongShareBottomSheet
import dev.sfg.orchard.mobile.ui.components.rememberArtworkPalette
import dev.sfg.orchard.mobile.ui.components.LocalPlayerClock
import dev.sfg.orchard.mobile.ui.components.LocalArtworkMotionEnabled
import dev.sfg.orchard.mobile.ui.components.rememberHandoffMarker
import dev.sfg.orchard.mobile.ui.components.rememberPlayerPresentation
import dev.sfg.orchard.mobile.ui.glass.LocalGlass
import dev.sfg.orchard.mobile.ui.glass.LocalGlassScene
import dev.sfg.orchard.mobile.ui.glass.glassSceneSource
import dev.sfg.orchard.mobile.ui.glass.glassWashSource
import dev.sfg.orchard.mobile.ui.glass.rememberGlassScene
import dev.sfg.orchard.mobile.ui.glass.rememberGlassStyle
import dev.sfg.orchard.mobile.ui.navigation.Routes
import dev.sfg.orchard.mobile.ui.scroll.OrchardScrollPhysics
import dev.sfg.orchard.mobile.model.artworkQuality
import dev.sfg.orchard.mobile.ui.components.LocalAnimatedArtworkQuality
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

@Composable
fun OrchardApp(viewModel: OrchardViewModel) {
    // SONIQRA draws its own status pill (clock/Wi-Fi/battery), so the phone
    // notification/status bar stays hidden; a swipe from the top edge shows
    // it transiently and it hides itself again.
    val soniqraView = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(soniqraView) {
        var ctx: android.content.Context? = soniqraView.context
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
        val window = (ctx as? android.app.Activity)?.window
        if (window != null) {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = androidx.core.view.WindowCompat.getInsetsController(window, soniqraView)
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
        onDispose { }
    }
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    // Open pages and their back stack belong to the previous source.
    LaunchedEffect(Unit) {
        viewModel.sourceSwitch.switches.collect {
            if (navController.currentDestination?.route == Routes.WELCOME) return@collect
            navController.navigate(Routes.HOME) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }
    // Structural playback only; the clock is handed to the few readers that draw time.
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val playbackClock = viewModel.playbackClock.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    val library by viewModel.library.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isMetered by viewModel.isNetworkMetered.collectAsStateWithLifecycle()
    val shareState by viewModel.shareState.collectAsStateWithLifecycle()
    val warning by viewModel.warning.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val releaseNotesPending by viewModel.releaseNotes.pending.collectAsStateWithLifecycle()
    val transitionMarker by viewModel.transitionMarker.collectAsStateWithLifecycle()
    val nonMusicSegment = viewModel.nonMusicSegment.collectAsStateWithLifecycle()
    val nonMusicSkip = remember(viewModel) {
        dev.sfg.orchard.mobile.ui.components.NonMusicSkip(nonMusicSegment, viewModel::skipNonMusic)
    }
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val videoDownloads by viewModel.videoDownloads.collectAsStateWithLifecycle()
    val qobuzStatus by viewModel.qobuzStatus.collectAsStateWithLifecycle()
    val bestMixJob by viewModel.bestMixJob.collectAsStateWithLifecycle()
    val maxActive by viewModel.maxActive.collectAsStateWithLifecycle()
    val albumQualityLoader: (suspend (dev.sfg.orchard.mobile.model.BrowseDetail) -> dev.sfg.orchard.mobile.model.QobuzAlbumQuality?)? =
        if (maxActive) viewModel::qobuzAlbumQuality else null
    // Transition plans belong to the phone's two-player engine, never a selected Connect target.
    val localTransitionMarker = rememberHandoffMarker(
        transitionMarker.takeIf { targets.selected is PlaybackTarget.LocalPhone },
        playback.currentTrack?.id,
    )
    val playerPresentation = rememberPlayerPresentation(playback, playbackClock, localTransitionMarker)
    val playerPlayback = playerPresentation.playback
    // Once the incoming song owns the mix, its scrubber is a normal full-track scrubber. The raw
    // overlap progress still drives the transition glow and artwork motion separately.
    val playerMarker = localTransitionMarker.takeUnless { playerPresentation.incomingDominant }

    // The player is an overlay, not a destination. As a destination the NavHost tore the
    // screen underneath out of the tree, so dragging the player down uncovered nothing but
    // black — and the pill it collapses into did not exist to animate towards.
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    // Search is an overlay, not a route; the nav bar's Search tab only raises it.
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var devicesOpen by rememberSaveable { mutableStateOf(false) }
    val chromeRoute = if (searchOpen) Routes.SEARCH else route
    val selectTopLevel: (String) -> Unit = { target ->
        if (target == Routes.SEARCH) searchOpen = true else navController.openTopLevel(target)
    }
    // Where the pill sits on screen, so the player can shrink into it rather than slide off.
    var readoutBounds by remember { mutableStateOf<Rect?>(null) }
    // And its thumbnail specifically, which the player's cover flies into.
    var readoutArtworkBounds by remember { mutableStateOf<Rect?>(null) }
    // Outlives the player so the cover can fly on the way in as well as on the way out.
    var playerCoverBounds by remember { mutableStateOf<Rect?>(null) }
    val dockCollapse = rememberDockCollapse()
    LaunchedEffect(route, searchOpen) { dockCollapse.collapsed = false }
    // Floating PiP (20055): leaving Home while a video plays keeps it
    // in the floating window over the new category/route.
    LaunchedEffect(route) {
        if (route != null && route != Routes.HOME &&
            dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.playingId.value != null
        ) {
            dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.floating.value = true
        }
    }

    val chromeHidden = route == Routes.LOGIN || route == Routes.ACCOUNT_SWITCH || route == Routes.WELCOME ||
        route == Routes.SPOTIFY_LOGIN || route == Routes.APPLE_MUSIC_LOGIN
    // Collection artwork runs under the status bar, so these screens take no top inset and
    // apply it themselves where the content actually needs it.
    val isDetail = route == Routes.DETAIL || route?.startsWith("detail") == true
    // Phone Home pads its own header for the status bar so rails scroll under it.
    val isPhoneHome = route == Routes.HOME && !dev.sfg.orchard.mobile.ui.foldable.isFoldableOrWideLayout()
    val artworkUnderStatusBar = isDetail || isPhoneHome

    // When in an album / collection, sample the album cover's palette so the frosted glass
    // and bottom navigation dynamically reflect the album being viewed.
    val detailState by viewModel.detail.collectAsStateWithLifecycle()
    val detailArtwork by viewModel.detailArtwork.collectAsStateWithLifecycle()
    val detailArtworkUrl = detailArtwork?.staticUrl?.takeIf { it.isNotBlank() }
        ?: (detailState as? LoadState.Content)?.value?.artworkUrl.orEmpty()

    val activeCoverUrl = if (isDetail && detailArtworkUrl.isNotBlank()) {
        detailArtworkUrl
    } else {
        playerPlayback.currentTrack?.artworkUrl.orEmpty()
    }

    // Sampled once here and handed to both the wash and the glass panes, so the cover the app is
    // tinted by and the cover its panes are tinted by can never disagree.
    val backdropPalette = rememberArtworkPalette(activeCoverUrl)
    val chosenAccent = if (settings.themeAccentArgb != 0) Color(settings.themeAccentArgb) else null
    val glassTint = animateColorAsState(
        targetValue = chosenAccent ?: backdropPalette.accent,
        animationSpec = tween(900),
        label = "GlassTint",
    )
    val glass = rememberGlassStyle(glassTint)
    val glassScene = rememberGlassScene()
    val effectiveAccent = glassTint.value
    val localLibraryUi = dev.sfg.orchard.mobile.ui.components.rememberLocalLibraryUi(viewModel.localLibrary)
    // Bug reports float above navigation so a capture can wander off and come back.
    val supportUi = dev.sfg.orchard.mobile.ui.support.rememberSupportUi()

    val baseDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density * settings.appZoom.coerceIn(0.8f, 1.3f),
            fontScale = baseDensity.fontScale,
        ),
        dev.sfg.orchard.mobile.ui.components.LocalAppLanguage provides settings.appLanguage,
        LocalAnimatedArtworkQuality provides settings.artworkQuality(isMetered),
        dev.sfg.orchard.mobile.ui.components.LocalLibraryUiLocal provides localLibraryUi,
        dev.sfg.orchard.mobile.ui.support.LocalSupportUi provides supportUi,
        dev.sfg.orchard.mobile.ui.components.LocalKawarpTuning provides remember(
            settings.backdropSpeed, settings.backdropIntensity, settings.backdropSaturation, settings.backdropBrightness,
        ) {
            dev.sfg.orchard.mobile.ui.components.KawarpTuning(
                settings.backdropSpeed, settings.backdropIntensity, settings.backdropSaturation, settings.backdropBrightness,
            )
        },
        LocalGlass provides glass,
        LocalGlassScene provides glassScene,
        LocalAccent provides effectiveAccent,
        LocalOverscrollFactory provides OrchardScrollPhysics.overscrollFactory,
        LocalPlayerClock provides playerPresentation.clock,
        dev.sfg.orchard.mobile.ui.components.LocalNonMusicSkip provides nonMusicSkip,
        dev.sfg.orchard.mobile.model.LocalBestMixJob provides bestMixJob,
        dev.sfg.orchard.mobile.model.LocalStartMix provides viewModel::startMix,
        dev.sfg.orchard.mobile.model.LocalQobuzLinked provides qobuzStatus.isConnected,
        dev.sfg.orchard.mobile.model.LocalMaxActive provides maxActive,
        dev.sfg.orchard.mobile.model.LocalQobuzAlbumQuality provides albumQualityLoader,
    ) {
        // System PiP (20057): only the video, no island/hints/feed.
        if (dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.inPip.value) {
            dev.sfg.orchard.mobile.ui.screens.SoniqraPipSurface(
                onResolveVideo = viewModel::resolveVideoStream,
            )
            return@CompositionLocalProvider
        }
        // Gamepad shortcuts, labelled by the tiny hint bar: LB/RB switch
        // tabs, Y opens search, X play/pause, B goes back. D-pad + A are
        // the normal Compose focus/click path.
        val gamepadKeys = Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || chromeHidden) {
                false
            } else {
                val tabs = listOf(Routes.HOME, Routes.LIBRARY, Routes.CREATE, Routes.SETTINGS)
                when (event.key) {
                    // While a video plays, LB/RB seek and X/Y are the
                    // player's (comments/channel): never steal them.
                    Key.ButtonL1, Key.ButtonR1 -> if (
                        dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.playingId.value != null
                    ) false else {
                        val step = if (event.key == Key.ButtonR1) 1 else -1
                        val index = tabs.indexOf(route).coerceAtLeast(0)
                        selectTopLevel(tabs[(index + step + tabs.size) % tabs.size])
                        true
                    }
                    // In Shorts, X/Y/B belong to the Short (comments,
                    // channel, back); the Shorts layer handles them.
                    Key.ButtonY -> if (dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive() || dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.playingId.value != null) false else { searchOpen = true; true }
                    Key.ButtonX -> if (dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive() || dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.playingId.value != null) false else { viewModel.togglePlayback(); true }
                    Key.ButtonB -> if (dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive()) false else when {
                        dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.keyboardOpen.value -> {
                            dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.keyboardOpen.value = false; true
                        }
                        searchOpen -> { searchOpen = false; true }
                        playerOpen -> { playerOpen = false; true }
                        devicesOpen -> { devicesOpen = false; true }
                        // B never leaves the app: at the root it just
                        // stays (or returns Home) and consumes the key.
                        else -> { if (!navController.popBackStack()) navController.openTopLevel(Routes.HOME); true }
                    }
                    else -> false
                }
            }
        }
        Scaffold(
            modifier = gamepadKeys,
            // Transparent so the artwork wash below shows through every screen.
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            // Collection artwork runs under the status bar, so those screens take no top inset.
            val contentInset = if (artworkUnderStatusBar) {
                Modifier.padding(bottom = padding.calculateBottomPadding())
            } else {
                Modifier.padding(padding)
            }

            // Everything the chrome floats over is recorded here, and only here. A pane cannot
            // blur a recording it is itself part of, which is why the pill and the bar were
            // lifted out of this box and into the overlay below.
            CompositionLocalProvider(LocalArtworkMotionEnabled provides !playerOpen) {
                Box(Modifier.fillMaxSize().then(if (devicesOpen) Modifier.blur(36.dp) else Modifier).then(if (chromeHidden) Modifier else Modifier.glassSceneSource(glassScene))) {
                    Box(Modifier.fillMaxSize().glassWashSource(glassScene)) {
                        ArtworkBackdrop(
                            palette = if (chosenAccent != null) backdropPalette.copy(accent = chosenAccent, top = chosenAccent, bottom = chosenAccent) else backdropPalette,
                            animated = settings.animatedBackground,
                        )
                        // Home, Settings and Library wear the current song; the shader idles once playback pauses.
                        dev.sfg.orchard.mobile.ui.components.HomeBackdrop(
                            visible = route == Routes.HOME || route == Routes.SETTINGS || route == Routes.LIBRARY,
                            artworkUrl = playerPlayback.currentTrack?.artworkUrl.orEmpty(),
                            isPlaying = playerPlayback.isPlaying && settings.animatedBackground,
                        )
                    }

                    val wideLayout = dev.sfg.orchard.mobile.ui.foldable.isFoldableOrWideLayout()
                    val contentModifier = Modifier.fillMaxSize().then(contentInset)
                        .then(if (wideLayout && !chromeHidden) Modifier.padding(start = 248.dp) else Modifier)

                    Box(contentModifier.nestedScroll(dockCollapse.connection)) {
                        OrchardNavigation(navController, viewModel, playback, targets, library, settings, onOpenSearch = { searchOpen = true })
                    }
                }
            }

            val activeDownloads = (downloads.values + videoDownloads)
                .filter {
                    it.isDownloading && it.progress < 1f &&
                        (it.totalBytes <= 0 || it.bytesDownloaded < it.totalBytes)
                }
            val downloadProgress: Float? = if (activeDownloads.isEmpty()) {
                null
            } else {
                val totalBytes = activeDownloads.sumOf { it.totalBytes }
                if (totalBytes > 0) {
                    (activeDownloads.sumOf { it.bytesDownloaded }.toFloat() / totalBytes)
                        .coerceIn(0f, 1f)
                } else {
                    activeDownloads.map { it.progress.coerceIn(0f, 1f) }.average().toFloat()
                }
            }
            val isFoldable = dev.sfg.orchard.mobile.ui.foldable.isFoldableOrWideLayout()
            val readout: @Composable (Modifier, (() -> Unit)?) -> Unit = { readoutModifier, onDevices ->
                CanopyReadout(
                    playback = playerPlayback,
                    transition = playerMarker,
                    mixProgress = playerPresentation.mixProgress,
                    modifier = readoutModifier.onGloballyPositioned { readoutBounds = it.boundsInRoot() },
                    onArtworkBounds = { readoutArtworkBounds = it },
                    onOpen = { playerOpen = true },
                    onToggle = viewModel::togglePlayback,
                    onNext = viewModel::next,
                    onPrevious = viewModel::previous,
                    onClear = {
                        playerOpen = false
                        viewModel.clearQueue()
                    },
                    onDevices = onDevices,
                    downloadProgress = if (onDevices != null) downloadProgress else null,
                )
            }

            Box(Modifier.fillMaxSize()) {
                // One single top pill: status (clock / Wi-Fi / battery) with the
                // mini island integrated at its right in portrait — never two
                // pills stacked, so the island cannot cover the status. The
                // outline only turns green while a download runs, filling with
                // the download progress; afterwards it returns to the theme
                // accent. It never follows the song progress.
                if (!chromeHidden &&
                    !dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive()
                ) {
                    // The island is only for downloads: showing the current
                    // song all the time made the pill span the whole width
                    // and cover the search bar in portrait. In portrait it
                    // shows compact inside the same pill. In landscape it
                    // does NOT: there the only download visualisation is the
                    // sidebar mini player's border filling green, so the
                    // status pill keeps just clock / Wi-Fi / battery with
                    // its normal theme outline (no duplicate progress).
                    val islandTrack = if (!playerOpen && !isFoldable && downloadProgress != null) {
                        activeDownloads.firstOrNull()?.track ?: playerPlayback.currentTrack
                    } else {
                        null
                    }
                    dev.sfg.orchard.mobile.ui.components.SoniqraStatusBar(
                        modifier = Modifier.align(Alignment.TopStart).zIndex(50f),
                        islandTitle = islandTrack?.title,
                        islandArtworkUrl = islandTrack?.artworkUrl.orEmpty(),
                        islandDownloadProgress = if (islandTrack != null) downloadProgress else null,
                        islandIsPlaying = playerPlayback.isPlaying,
                        // Tapping anywhere on the top-left pill toggles
                        // Downloads: it always opens, download running or
                        // not, and tapping it again folds Downloads away
                        // back to the previous tab. No extra back button.
                        onIslandClick = {
                            if (route == Routes.DOWNLOADS) {
                                if (!navController.popBackStack()) {
                                    navController.openTopLevel(Routes.HOME)
                                }
                            } else {
                                navController.navigate(Routes.DOWNLOADS) {
                                    launchSingleTop = true
                                }
                            }
                        },
                    )
                }
                // Portrait: the hint bar is part of the dock layout, so it
                // never floats over content. Foldable keeps it by the sidebar.
                if (!chromeHidden && !playerOpen && isFoldable &&
                    !dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive()
                ) {
                    dev.sfg.orchard.mobile.ui.components.GamepadHintBar(
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp, start = 248.dp)
                            .zIndex(45f),
                    )
                }
                if (!chromeHidden) {
                    Box(Modifier.fillMaxSize()) { // chrome edge-to-edge: sidebar reaches the notch
                        if (isFoldable) {
                            dev.sfg.orchard.mobile.ui.foldable.SoniqraSidebar(
                                currentRoute = chromeRoute,
                                onSelect = selectTopLevel,
                                onSearch = { searchOpen = true },
                                showSettings = settings.showSettingsTab,
                                modifier = Modifier.align(Alignment.TopStart).fillMaxHeight(),
                            ) {
                                readout(Modifier.fillMaxWidth()) { devicesOpen = true }
                            }
                        } else {
                            OrchardDock(
                                currentRoute = chromeRoute,
                                onSelect = selectTopLevel,
                                onSearch = { searchOpen = true },
                                collapsed = dockCollapse.collapsed && playerPlayback.currentTrack != null,
                                onExpand = { dockCollapse.collapsed = false },
                                showSettings = settings.showSettingsTab,
                                modifier = Modifier.align(Alignment.BottomCenter),
                            ) {
                                readout(Modifier, null)
                            }
                        }
                    }
                }

                // Above the chrome so its scrim dims the bar too, below the player so a played
                // result can still open the full-screen view.
                SearchOverlayHost(
                    open = searchOpen,
                    onClose = { searchOpen = false },
                    nav = navController,
                    viewModel = viewModel,
                    library = library,
                    backdropArtworkUrl = playerPlayback.currentTrack?.artworkUrl.orEmpty(),
                    backdropPlaying = playerPlayback.isPlaying && settings.animatedBackground,
                    // These routes already draw this backdrop underneath.
                    showBackdrop = route != Routes.HOME && route != Routes.SETTINGS && route != Routes.LIBRARY,
                    onOpenPlayer = { playerOpen = true },
                    modifier = Modifier.zIndex(40f),
                )

                // Sibling of the padded content rather than a child of it: the player is
                // edge-to-edge and draws its own insets, and it has to paint over the pill
                // it collapses into.
                // Floating video PiP inside the app (20055), above
                // content/chrome, below the full music player.
                dev.sfg.orchard.mobile.ui.screens.SoniqraFloatingVideo(
                    onResolveVideo = viewModel::resolveVideoStream,
                    onExpand = {
                        dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState
                            .floating.value = false
                        dev.sfg.orchard.mobile.ui.screens.SoniqraYouTubeTabState.current =
                            dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState
                                .playingTab.value
                        runCatching {
                            dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilterState.current =
                                dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter.VIDEOS
                        }
                        navController.openTopLevel(Routes.HOME)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 118.dp)
                        .zIndex(48f),
                )

                NowPlayingOverlay(
                    open = playerOpen,
                    onOpenChange = { playerOpen = it },
                    collapseBounds = readoutBounds,
                    collapseArtworkBounds = readoutArtworkBounds,
                    restingCoverBounds = playerCoverBounds,
                    onRestingCoverBounds = { playerCoverBounds = it },
                    nav = navController,
                    viewModel = viewModel,
                    playback = playerPlayback,
                    transition = localTransitionMarker,
                    mixProgress = playerPresentation.mixProgress,
                    targets = targets,
                    library = library,
                    settings = settings,
                    modifier = Modifier.zIndex(50f),
                )

                if (devicesOpen) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).zIndex(55f))
                    Box(Modifier.zIndex(56f)) {
                        DevicesSheetHost(viewModel, targets) { devicesOpen = false }
                    }
                }

                // Over the player too: a bug in the full player is still a bug worth a screenshot.
                dev.sfg.orchard.mobile.ui.support.SupportHost(
                    ui = supportUi,
                    page = if (playerOpen) "now-playing" else route.orEmpty(),
                    modifier = Modifier.zIndex(60f),
                )

                dev.sfg.orchard.mobile.ui.components.WarningBanner(
                    message = warning,
                    onDismiss = viewModel::dismissWarning,
                    // Bottom, above navigation/mini player: Guille does
                    // not want the download window at the top (20042).
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 118.dp)
                        .zIndex(100f),
                )

                run {
                    dev.sfg.orchard.mobile.ui.components.UpdateDialog(
                        state = updateState,
                        onInstall = viewModel::installUpdate,
                        onDismiss = viewModel::dismissUpdate,
                    )

                    // An offered update takes precedence; its own notes follow the install.
                    if (releaseNotesPending && !chromeHidden && updateState is dev.sfg.orchard.mobile.UpdateState.Idle) {
                        dev.sfg.orchard.mobile.ui.components.ReleaseNotesDialog(onDismiss = viewModel.releaseNotes::dismiss)
                    }

                    dev.sfg.orchard.mobile.ui.components.NpuDialogHost(settings, viewModel::updateSettings)
                }
            }
        }

        shareState?.let { state ->
            SongShareBottomSheet(
                state = state,
                onDismiss = viewModel::dismissShare,
            )
        }
    }
}

internal fun NavHostController.openTopLevel(route: String) {
    val startId = graph.findStartDestination().id
    popBackStack(startId, false)
    navigate(route) {
        popUpTo(startId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

internal fun LibraryFilter.sourceTitle(): String = when (this) {
    LibraryFilter.PLAYLISTS -> "Your playlists"
    LibraryFilter.ARTISTS -> "Your artists"
    LibraryFilter.ALBUMS -> "Your albums"
    LibraryFilter.SONGS -> "Liked songs"
    LibraryFilter.RECENT -> "Recently played"
    LibraryFilter.DOWNLOADS -> "Downloads"
    LibraryFilter.LOCAL -> "Local files"
}

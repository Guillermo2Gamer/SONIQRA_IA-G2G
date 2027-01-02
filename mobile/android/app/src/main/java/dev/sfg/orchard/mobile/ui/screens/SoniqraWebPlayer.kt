package dev.sfg.orchard.mobile.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.sfg.orchard.mobile.ui.components.rememberGamepadConnected
import dev.sfg.orchard.mobile.ui.theme.LocalAccent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The real mobile watch page inside SONIQRA, not the embed: embeds
 * answer many normal videos with error 152, the watch page plays them
 * with the account session. Only YouTube's own top/pivot bars are
 * hidden by CSS; nothing is pinned or ancestor-hidden, which broke
 * the video surface in 20037 (sound with a black screen) even though
 * the plain page in 20035 showed the picture. The 16:9 box clips the
 * page right below the player, so it reads as a clean player.
 * Autoplay is unmuted by script: the page mutes it and shows an
 * "ACTIVAR SONIDO" overlay even when gestures are not required.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun YouTubeWebPlayer(
    videoId: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    shorts: Boolean = false,
    onShortsBack: (() -> Unit)? = null,
) {
    // Shorts gamepad: D-pad/stick up-down changes Short, A pauses,
    // double A likes (YouTube's own button), X comments, Y channel,
    // Select share, B back. Left/right are never consumed, so focus
    // can always leave to SONIQRA navigation: no trap.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var pendingA by remember { mutableStateOf<Job?>(null) }
    var shortsFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val gamepadConnected = rememberGamepadConnected()
    val accent = LocalAccent.current
    fun js(script: String) { SoniqraShortsGamepad.webView?.evaluateJavascript(script, null) }
    fun shortsKey(key: Key): Boolean {
        if (!shorts) {
            // Normal video, total gamepad: A pause, double A like,
            // X comments, Y channel, Select share, LB/RB seek,
            // D-pad left/right seek too. Focus can still leave with
            // up/down to SONIQRA navigation.
            return when (key) {
                Key.ButtonA, Key.DirectionCenter, Key.Enter -> {
                    val pending = pendingA
                    if (pending != null && pending.isActive) {
                        pending.cancel(); pendingA = null
                        js(SHORTS_CLICK_JS.replace("%WHAT%", "like"))
                    } else {
                        pendingA = scope.launch {
                            delay(300); pendingA = null; js(SHORTS_TOGGLE_JS)
                        }
                    }
                    true
                }
                Key.ButtonX -> { js(SHORTS_CLICK_JS.replace("%WHAT%", "comment")); true }
                Key.ButtonY -> { js(SHORTS_CLICK_JS.replace("%WHAT%", "channel")); true }
                Key.ButtonSelect -> { js(SHORTS_CLICK_JS.replace("%WHAT%", "share")); true }
                Key.ButtonL1, Key.DirectionLeft -> { js(SEEK_JS.replace("%SEC%", "-10")); true }
                Key.ButtonR1, Key.DirectionRight -> { js(SEEK_JS.replace("%SEC%", "10")); true }
                else -> false
            }
        }
        return when (key) {
            Key.DirectionDown -> { js(SHORTS_STEP_JS.replace("%DIR%", "1")); true }
            Key.DirectionUp -> { js(SHORTS_STEP_JS.replace("%DIR%", "-1")); true }
            Key.ButtonA, Key.DirectionCenter, Key.Enter -> {
                val pending = pendingA
                if (pending != null && pending.isActive) {
                    // Second A inside the window: like, no pause toggle.
                    pending.cancel(); pendingA = null
                    js(SHORTS_CLICK_JS.replace("%WHAT%", "like"))
                } else {
                    pendingA = scope.launch {
                        delay(300)
                        pendingA = null
                        js(SHORTS_TOGGLE_JS)
                    }
                }
                true
            }
            Key.ButtonX -> { js(SHORTS_CLICK_JS.replace("%WHAT%", "comment")); true }
            Key.ButtonY -> { js(SHORTS_CLICK_JS.replace("%WHAT%", "channel")); true }
            Key.ButtonSelect -> { js(SHORTS_CLICK_JS.replace("%WHAT%", "share")); true }
            Key.ButtonB, Key.Back -> { onShortsBack?.invoke(); true }
            else -> false
        }
    }
    // Focus only exists for the gamepad. A permanently focusable
    // box ate Guille's first tap (it just took focus, the WebView
    // never saw it), so every control needed a double tap (20048).
    LaunchedEffect(gamepadConnected) {
        if (gamepadConnected) runCatching { focusRequester.requestFocus() }
    }
    if (shorts) {
        DisposableEffect(Unit) {
            var lastStep = 0L
            SoniqraShortsGamepad.handler = { dir ->
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastStep > 450) {
                    lastStep = now
                    js(SHORTS_STEP_JS.replace("%DIR%", dir.toString()))
                }
            }
            onDispose { SoniqraShortsGamepad.handler = null }
        }
    }
    var webView by remember { mutableStateOf<WebView?>(null) }
    // Black cover from the very first composition, before the page
    // even loads: the grey play poster flashed for ~1 s in 20042
    // because poster removal only ran after page start. The cover
    // lifts only when the video is really playing (first frame),
    // with a timeout so controls can never stay hidden forever.
    var firstFrame by remember(videoId) { mutableStateOf(shorts) }
    LaunchedEffect(videoId) {
        if (shorts) return@LaunchedEffect
        // 20055: the cover NEVER lifts on a timeout. The 15 s forced
        // lift in 20046 is exactly how Guille still saw the grey play
        // poster: a slow start outlived the timeout and the poster
        // underneath was revealed. The cover is touch-transparent
        // (no clickable), so native controls still receive taps
        // through it; it only lifts on a real first frame of the
        // largest video on the page (not a hidden preview), and it
        // also reports real web playback for PiP/background gating.
        while (true) {
            delay(250)
            webView?.evaluateJavascript(
                "(function(){var best=null,area=0;" +
                    "document.querySelectorAll('video').forEach(function(v){" +
                    "var r=v.getBoundingClientRect();var a=r.width*r.height;" +
                    "if(a>area){area=a;best=v;}});" +
                    "var live=!!(best&&!best.paused&&best.currentTime>0.05&&" +
                    "best.readyState>=3&&best.videoWidth>0);" +
                    "return live?'live':(best&&!best.paused?'playing':'idle');})()",
            ) { result ->
                SoniqraVideoState.webPlaying.value =
                    result == "\"live\"" || result == "\"playing\""
                if (result == "\"live\"") firstFrame = true
            }
        }
    }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(boxSize) {
        if (boxSize == IntSize.Zero) return@LaunchedEffect
        // Rotation (20061): the page kept the landscape player size
        // (video small and centred in portrait) and paused itself;
        // the pause watcher then marked it as the user's pause, so
        // nothing ever resumed it. On every size change, force a
        // relayout at the new size and resume unless the user had
        // explicitly paused before rotating.
        delay(120)
        webView?.evaluateJavascript(RESIZE_RESUME_JS, null)
    }
    var customView by remember { mutableStateOf<android.view.View?>(null) }
    var customCallback by remember {
        mutableStateOf<WebChromeClient.CustomViewCallback?>(null)
    }
    DisposableEffect(Unit) {
        onDispose {
            customCallback?.onCustomViewHidden()
            // Park the warm view instead of destroying it: engine, DNS,
            // TLS, cookies and the page's JS stay alive for the next
            // video, which is most of the ~10 s entry cost.
            SoniqraVideoState.webPlaying.value = false
            webView?.let { SoniqraWebWarm.park(it) }
            webView = null
        }
    }
    if (customView != null) {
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
                if (!firstFrame) {
                    Box(Modifier.fillMaxSize().background(Color.Black))
                }
            }
        }
    }
    Box(
        modifier
            .onSizeChanged { if (it != boxSize) boxSize = it }
            .then(if (shorts) Modifier else Modifier.clip(RoundedCornerShape(14.dp)))
            .background(Color.Black)
            .then(
                // Only focusable with a controller connected: without
                // one, focusable() swallowed the first touch and a
                // single tap never reached the player (20048).
                if (gamepadConnected) Modifier
                    .onPreviewKeyEvent { event ->
                        event.type == KeyEventType.KeyDown && shortsKey(event.key)
                    }
                    .focusRequester(focusRequester)
                    .onFocusChanged { shortsFocused = it.hasFocus }
                    .focusable()
                    .then(
                        if (shortsFocused) {
                            Modifier.border(3.dp, accent)
                        } else Modifier,
                    )
                else Modifier,
            ),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                SoniqraWebWarm.take(context).apply {
                    // Inject as soon as navigation starts, not only on
                    // page-finished: the script polls for the player,
                    // so unmute/fill land seconds earlier.
                    webViewClient = object : WebViewClient() {
                        // Never leave the player for a white page: taps
                        // and redirects that would navigate to home,
                        // sign-in or another site are stopped here and
                        // the watch/shorts page is reloaded instead.
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                        ): Boolean {
                            val url = request?.url?.toString().orEmpty()
                            val allowed = url.contains("m.youtube.com/watch") ||
                                url.contains("m.youtube.com/shorts/") ||
                                url.contains("youtube.com/watch") ||
                                url.contains("accounts.google.com") ||
                                url.contains("consent.youtube.com")
                            if (!allowed && url.isNotBlank()) {
                                view?.loadWatchPage(videoId, shorts)
                                return true
                            }
                            return false
                        }

                        // Ad requests never load: known ad hosts and
                        // YouTube's own ad endpoints get an empty reply.
                        // The video itself comes from googlevideo, which
                        // is never touched, so playback stays visible.
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                        ): android.webkit.WebResourceResponse? {
                            val url = request?.url?.toString().orEmpty()
                            val host = request?.url?.host.orEmpty()
                            val isAd = host.contains("doubleclick") ||
                                host.contains("googlesyndication") ||
                                host.contains("googleadservices") ||
                                host.contains("googleads") ||
                                url.contains("/pagead/") ||
                                url.contains("/api/stats/ads") ||
                                url.contains("/get_midroll_") ||
                                url.contains("youtube.com/ptracking")
                            return if (isAd) {
                                android.webkit.WebResourceResponse(
                                    "text/plain", "utf-8",
                                    java.io.ByteArrayInputStream(ByteArray(0)),
                                )
                            } else null
                        }

                        override fun onPageStarted(
                            view: WebView?,
                            url: String?,
                            favicon: android.graphics.Bitmap?,
                        ) {
                            view?.evaluateJavascript(AD_SKIP_JS, null)
                            if (!shorts) view?.evaluateJavascript(TOUCH_JS, null)
                            view?.evaluateJavascript(
                                if (shorts) UNMUTE_ONLY_JS else FILL_AND_UNMUTE_JS, null,
                            )
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            view?.evaluateJavascript(AD_SKIP_JS, null)
                            if (!shorts) view?.evaluateJavascript(TOUCH_JS, null)
                            view?.evaluateJavascript(
                                if (shorts) UNMUTE_ONLY_JS else FILL_AND_UNMUTE_JS, null,
                            )
                        }
                    }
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
                    if (shorts) {
                        // Keys belong to the Compose layer above; touch
                        // scrolling still works without view focus.
                        isFocusable = false
                        isFocusableInTouchMode = false
                        SoniqraShortsGamepad.webView = this
                    }
                    webView = this
                    SoniqraWebWarm.active = this
                    if (tag != videoId) {
                        tag = videoId
                        loadWatchPage(videoId, shorts)
                    } else {
                        // Same video re-attached (PiP in/out, rotation):
                        // never reload (that lost position and showed
                        // black); just resume unless user paused.
                        onResume()
                        evaluateJavascript(RESIZE_RESUME_JS, null)
                    }
                }
            },
            update = { view ->
                if (shorts) SoniqraShortsGamepad.webView = view
                if (view.tag != videoId) {
                    view.tag = videoId
                    view.loadWatchPage(videoId, shorts)
                }
            },
        )
        if (!firstFrame) {
            Box(Modifier.fillMaxSize().background(Color.Black))
        }
        // No fullscreen button of ours: YouTube's own native one is
        // already inside the player, and two of them confused Guille
        // in 20041. Same rule as Shorts: only native buttons.
    }
}


/**
 * One warm WebView for the YouTube space. Entering YouTube preloads
 * the mobile site (engine, DNS/TLS, cookies, player JS), so opening
 * a video only pays the watch-page navigation, not a cold WebView.
 * The view is parked, never destroyed, between videos.
 */
internal object SoniqraWebWarm {
    private var parked: WebView? = null
    /** The WebView currently showing a video, for background/PiP. */
    var active: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun warm(context: android.content.Context) {
        if (parked != null) return
        parked = create(context).apply {
            loadUrl(
                "https://m.youtube.com/?hl=es-419&gl=MX",
                mapOf("Accept-Language" to "es-419,es;q=0.9"),
            )
        }
    }

    fun take(context: android.content.Context): WebView {
        val view = parked ?: create(context)
        parked = null
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.onResume()
        return view
    }

    fun park(view: WebView) {
        // 20057: re-attaching for PiP/background must not pause the
        // sound; only park-pause when no video is meant to play.
        val keepPlaying = SoniqraVideoState.inPip.value ||
            SoniqraVideoState.playingId.value != null
        if (!keepPlaying) {
            if (active === view) active = null
            view.evaluateJavascript(
                "document.querySelectorAll('video').forEach(function(v){v.pause();});",
                null,
            )
        }
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        // A parked page keeps its JS timers and decoder warm; pausing
        // the view stops that background work from stealing frames
        // from the rest of the app while it waits for the next video.
        if (!keepPlaying) view.onPause()
        if (parked == null) parked = view else if (!keepPlaying) view.destroy() else parked = view
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(context: android.content.Context): WebView =
        WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            // No overview/wide-viewport scaling: it shrank the player
            // into the small letterboxed page seen in 20035.
            settings.loadWithOverviewMode = false
            settings.useWideViewPort = false
            settings.textZoom = 100
            // Pinch is handled by TOUCH_JS on the video itself
            // (stretch/zoom); page zoom would fight it.
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            // Plain Chrome mobile agent: the default WebView agent
            // carries "; wv" and YouTube serves it a degraded player.
            settings.userAgentString = CHROME_MOBILE_UA
            // The login WebView already stored this account's YouTube
            // cookies here, so pages open signed in, in Spanish.
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            setBackgroundColor(android.graphics.Color.BLACK)
            // Hardware surface: software rendering showed sound with
            // a black picture on Guille's phone.
            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                setRendererPriorityPolicy(
                    WebView.RENDERER_PRIORITY_IMPORTANT, true,
                )
            }
        }
}

private const val SEEK_JS = """
(function(){
  var v = document.querySelector('video');
  if (v) v.currentTime = Math.max(0, v.currentTime + (%SEC%));
})();
"""

private const val CHROME_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

private fun WebView.loadWatchPage(videoId: String, shorts: Boolean) {
    val path = if (shorts) "shorts/$videoId" else "watch?v=$videoId"
    loadUrl(
        "https://m.youtube.com/$path?hl=es-419&gl=MX&autoplay=1&mute=0",
        mapOf("Accept-Language" to "es-419,es;q=0.9"),
    )
}

// Ads (20044): Guille saw pre/mid-roll ads in the native player.
// Three layers, none of which touches the real video: ad requests
// are blocked in shouldInterceptRequest above; sponsored cards and
// overlays are hidden by CSS; and if an ad still plays, this script
// clicks "Omitir anuncio" the moment it appears, otherwise mutes it,
// speeds it to 16x and seeks to its end, then restores sound and
// normal speed for the real video. Detection uses the player's own
// ad-showing/ad-interrupting classes, so normal playback (including
// the visible picture fixed in 20041) is never seeked or muted.
private const val AD_SKIP_JS = """
(function(){
  if (window.__soniqraAdSkip) return;
  window.__soniqraAdSkip = 1;
  function style(){
    if (!document.head || document.getElementById('soniqra-noads')) return;
    var css = document.createElement('style');
    css.id = 'soniqra-noads';
    css.textContent =
      '.ytp-ad-overlay-container,.ytp-ad-player-overlay,' +
      '.ytp-ad-player-overlay-layout,.ytp-ad-image-overlay,' +
      'ytm-companion-ad-renderer,ytm-promoted-sparkles-web-renderer,' +
      'ytm-promoted-video-renderer,ytm-ad-slot-renderer,' +
      'ytm-statement-banner-renderer,.ytp-ad-module,' +
      'ytm-rich-item-renderer:has(ytm-ad-slot-renderer)' +
      '{display:none!important}';
    document.head.appendChild(css);
  }
  function fix(){
    style();
    var close = document.querySelector(
      '.ytp-ad-overlay-close-button,.ytp-ad-overlay-close-container');
    if (close) close.click();
    var skip = document.querySelector(
      '.ytp-skip-ad-button,.ytp-ad-skip-button,' +
      '.ytp-ad-skip-button-modern,.ytp-skip-ad-button__text,' +
      'button[aria-label*="Omitir anuncio" i],' +
      'button[aria-label*="Skip ad" i]');
    if (skip) skip.click();
    var player = document.querySelector('.html5-video-player');
    var ad = !!(player && (player.classList.contains('ad-showing') ||
      player.classList.contains('ad-interrupting'))) || !!skip;
    var v = document.querySelector('video');
    if (!v) return;
    if (ad) {
      window.__soniqraInAd = 1;
      v.muted = true;
      try { v.playbackRate = 16; } catch (e) {}
      if (isFinite(v.duration) && v.duration > 0 &&
          v.currentTime < v.duration - 0.05) {
        try { v.currentTime = v.duration; } catch (e) {}
      }
    } else if (window.__soniqraInAd) {
      window.__soniqraInAd = 0;
      try { v.playbackRate = 1; } catch (e) {}
      v.muted = false;
      if (v.volume < 1) v.volume = 1;
    }
  }
  fix();
  setInterval(fix, 400);
})();
"""


// Touch (20044): pinch to stretch/zoom the picture, double-tap
// center toggles fill-screen stretch, double-tap sides seek 10 s,
// tap/drag on a taller progress bar seeks, and native buttons get
// bigger touch targets. Normal video only; Shorts keep their
// native swipe. Never seeks or stretches during an ad.
private const val TOUCH_JS = """
(function(){
  if (window.__soniqraTouch) return;
  window.__soniqraTouch = 1;
  function style(){
    if (!document.head || document.getElementById('soniqra-touch')) return;
    var css = document.createElement('style');
    css.id = 'soniqra-touch';
    css.textContent =
      '*{-webkit-tap-highlight-color:transparent!important}' +
      // touch-action:none on the player surface: with
      // 'manipulation' the browser claimed the pinch as its own
      // page-zoom gesture (disabled in settings), touchmove was
      // cancelled and pinch did nothing at all (20048).
      '.html5-video-player,video,#player,#movie_player,' +
      '.player-container,.ytp-touch-mode{touch-action:none!important}' +
      '.ytp-button{min-width:52px!important;min-height:52px!important}' +
      '.ytp-progress-bar-container{height:30px!important;' +
      'display:flex!important;align-items:center!important}' +
      '.ytp-progress-bar{height:6px!important;width:100%!important}' +
      '.ytp-scrubber-button{width:18px!important;height:18px!important}';
    document.head.appendChild(css);
  }
  var scale = 1, stretch = false, pinchStart = 0, scaleStart = 1;
  // The page can hold several <video> elements; scale the one
  // actually on screen (largest), not just the first in the DOM.
  function visibleVideo(){
    var vs = document.querySelectorAll('video'), best = null, area = 0;
    for (var i = 0; i < vs.length; i++) {
      var r = vs[i].getBoundingClientRect();
      if (r.width * r.height > area) { area = r.width * r.height; best = vs[i]; }
    }
    return best;
  }
  function apply(){
    var v = visibleVideo();
    if (!v) return;
    v.style.setProperty('transform', 'scale(' + scale + ')', 'important');
    v.style.setProperty('transform-origin', 'center center', 'important');
    v.style.objectFit = stretch ? 'fill' : '';
  }
  function dist(t){
    var dx = t[0].clientX - t[1].clientX;
    var dy = t[0].clientY - t[1].clientY;
    return Math.sqrt(dx*dx + dy*dy);
  }
  var pinching = false, pendingTap = 0, tapStartX = 0, tapStartY = 0;
  document.addEventListener('touchstart', function(e){
    style();
    if (e.touches.length === 1) {
      tapStartX = e.touches[0].clientX;
      tapStartY = e.touches[0].clientY;
    }
    if (e.touches.length === 2) {
      pinchStart = dist(e.touches); scaleStart = scale;
      pinching = true; lastTap = 0;
      if (pendingTap) { clearTimeout(pendingTap); pendingTap = 0; }
    }
  }, {passive:true});
  document.addEventListener('touchcancel', function(){
    pinchStart = 0; pinching = false;
  }, {passive:true});
  document.addEventListener('touchmove', function(e){
    if (e.touches.length === 2 && pinchStart > 0) {
      e.preventDefault();
      scale = Math.max(1, Math.min(3,
        scaleStart * dist(e.touches) / pinchStart));
      if (scale <= 1.02) scale = 1;
      apply();
    }
  }, {passive:false});
  var lastTap = 0, lastX = 0;
  // One tap pauses/plays (20050). The toggle waits out the
  // double-tap window so a second tap still seeks/stretches
  // instead of pausing; the native pause button keeps working
  // on its own and the pause watcher below keeps it paused.
  function togglePlay(){
    var v = visibleVideo();
    if (!v) return;
    if (v.paused) {
      window.__soniqraUserPaused = false;
      var pr = v.play(); if (pr) pr.catch(function(){});
    } else {
      window.__soniqraUserPaused = true;
      window.__soniqraLastUserAction = Date.now();
      v.pause();
    }
  }
  document.addEventListener('touchend', function(e){
    // Releasing a pinch is not a tap: never seek/stretch from it.
    if (pinching) {
      if (e.touches.length === 0) { pinching = false; pinchStart = 0; }
      return;
    }
    if (window.__soniqraInAd) return;
    var t = e.changedTouches[0];
    if (!t) return;
    // A scroll/drag release is not a tap: never pause from it.
    if (Math.abs(t.clientX - tapStartX) > 14 ||
        Math.abs(t.clientY - tapStartY) > 14) { lastTap = 0; return; }
    var el = document.elementFromPoint(t.clientX, t.clientY);
    if (!el) return;
    // Progress bar: tap or release after drag seeks there.
    var bar = el.closest ? el.closest(
      '.ytp-progress-bar-container,.ytp-progress-bar,.ytp-chrome-bottom') : null;
    var v = visibleVideo();
    if (bar && v && isFinite(v.duration) && v.duration > 0 &&
        t.clientY > window.innerHeight * 0.55) {
      var r = bar.getBoundingClientRect();
      var ratio = Math.max(0, Math.min(1, (t.clientX - r.left) / r.width));
      // Only when the touch is on the bar strip itself.
      if (Math.abs(t.clientY - (r.top + r.height/2)) < 26) {
        v.currentTime = ratio * v.duration;
        return;
      }
    }
    if (el.closest && el.closest(
      'button,a,.ytp-chrome-bottom,.ytp-chrome-top')) return;
    var now = Date.now();
    if (now - lastTap < 320 && Math.abs(t.clientX - lastX) < 90) {
      lastTap = 0;
      if (pendingTap) { clearTimeout(pendingTap); pendingTap = 0; }
      if (!v) return;
      var third = window.innerWidth / 3;
      if (t.clientX < third) v.currentTime = Math.max(0, v.currentTime - 10);
      else if (t.clientX > third * 2) v.currentTime = v.currentTime + 10;
      else { stretch = !stretch; if (!stretch) scale = 1; apply(); }
    } else {
      lastTap = now; lastX = t.clientX;
      if (pendingTap) clearTimeout(pendingTap);
      pendingTap = setTimeout(function(){
        pendingTap = 0; lastTap = 0; togglePlay();
      }, 320);
    }
  }, {passive:true});
  style();
})();
"""

// CSS-only cleanup plus unmute/play. Never hide siblings or pin the
// player: 20037 did that and the picture went black while the sound
// kept playing. Runs on an interval because the page builds the
// player after load and re-mutes on some transitions.
private const val FILL_AND_UNMUTE_JS = """
(function(){
  if (window.__soniqraFill) return;
  window.__soniqraFill = 1;
  // Strip the poster the instant a video element appears or gets
  // one, instead of waiting for the next fix() pass (20046).
  try {
    new MutationObserver(function(){
      document.querySelectorAll('video[poster]').forEach(function(v){
        v.removeAttribute('poster');
      });
    }).observe(document.documentElement,
      {childList:true, subtree:true, attributes:true,
       attributeFilter:['poster']});
  } catch (e) {}
  function style(){
    if (!document.head) return;
    if (document.getElementById('soniqra-css')) return;
    var css = document.createElement('style');
    css.id = 'soniqra-css';
    css.textContent =
      'html,body{margin:0!important;padding:0!important;background:#000!important;overflow-x:hidden!important}' +
      // PiP window (20061): the watch page below the player is
      // white; in the small floating window it showed as a white
      // displaced page around the video. Everything is black and
      // the below-player sections never render.
      'ytm-app,#app,ytm-watch,ytm-watch-flexy,#page{background:#000!important}' +
      'ytm-single-column-watch-next-results-renderer,' +
      'ytm-item-section-renderer,ytm-comments-entry-point-header-renderer,' +
      '#related,#comments,ytm-engagement-panel-section-list-renderer' +
      '{display:none!important}' +
      'ytm-mobile-topbar-renderer,ytm-pivot-bar-renderer,#header-bar,' +
      'ytm-header-bar,header,#masthead,.mobile-topbar-header{display:none!important}' +
      // No white strip, no grey play poster before the video starts:
      // clean black while it loads (20042).
      '#player,ytm-player,.player-container,.html5-video-player,' +
      '.ytp-cued-thumbnail-overlay{background:#000!important}' +
      '.ytp-cued-thumbnail-overlay,.ytp-large-play-button,' +
      '.ytp-poster,.player-poster,.ytp-cued-thumbnail-overlay-image,' +
      '#player [class*="poster"],.html5-video-player [class*="poster"],' +
      'ytm-player [class*="poster"],.ytp-spinner{display:none!important;' +
      'opacity:0!important;visibility:hidden!important}' +
      // The video element itself stays invisible (black behind it)
      // until it is really playing, so its grey poster can never
      // flash, not even for a second (20046).
      'video{opacity:0!important;background:#000!important}' +
      'video.soniqra-live{opacity:1!important}' +
      // The page's own title/channel block under the player: SONIQRA
      // already shows the title once below, so this copy only
      // duplicated it (20041). Metadata only, never the player.
      'ytm-slim-video-metadata-renderer,ytm-video-description-header-renderer,' +
      'ytm-slim-owner-renderer,.slim-video-information-title,' +
      'ytm-slim-video-metadata-section-renderer{display:none!important}';
    document.head.appendChild(css);
  }
  var startedAt = Date.now();
  // A pause only counts as the USER's pause when a real user action
  // (tap/click/key, or our own toggle scripts) happened just before
  // it. Rotation, detach/re-attach, PiP and the page itself also
  // pause the video; marking those as user pauses (the old watcher
  // did) left it paused forever after rotating (20061).
  if (!window.__soniqraUserActionWatch) {
    window.__soniqraUserActionWatch = 1;
    ['touchend','click','keydown'].forEach(function(ev){
      document.addEventListener(ev, function(){
        window.__soniqraLastUserAction = Date.now();
      }, true);
    });
  }
  // Background playback (20055): the page pauses itself when it
  // thinks it is hidden (app minimised / PiP / screen off). It is
  // never hidden as far as the player is concerned.
  try {
    Object.defineProperty(document, 'hidden', {get: function(){ return false; }});
    Object.defineProperty(document, 'visibilityState',
      {get: function(){ return 'visible'; }});
    document.addEventListener('visibilitychange',
      function(e){ e.stopImmediatePropagation(); }, true);
  } catch (e) {}
  function fix(){
    style();
    if (window.scrollY > 0) window.scrollTo(0, 0);
    document.querySelectorAll(
      '.ytp-cued-thumbnail-overlay,.ytp-large-play-button,' +
      '#player [class*="poster"],.html5-video-player [class*="poster"]'
    ).forEach(function(el){ el.style.display = 'none'; });
    var unmute = document.querySelector(
      '.ytp-unmute, button[aria-label*="Activar sonido" i], ' +
      'button[aria-label*="Unmute" i], button[aria-label*="sonido" i]');
    if (unmute) unmute.click();
    document.querySelectorAll('video').forEach(function(v){
      if (!v.__soniqraPauseWatch) {
        v.__soniqraPauseWatch = 1;
        v.addEventListener('playing', function(){
          window.__soniqraWasPlaying = 1;
          window.__soniqraUserPaused = false;
        });
        v.addEventListener('pause', function(){
          // Only an explicit pause is the user's (20050: the native
          // pause button must stay paused). A pause with no user
          // action just before it is rotation/detach/page: clear the
          // flag so the fix loop below resumes it (20061).
          if (window.__soniqraWasPlaying && !window.__soniqraInAd &&
              !v.ended) {
            window.__soniqraUserPaused =
              Date.now() - (window.__soniqraLastUserAction || 0) < 1200;
          }
        });
      }
      if (window.__soniqraInAd) return;
      if (v.muted) v.muted = false;
      if (v.volume < 1) v.volume = 1;
      if (v.hasAttribute('poster')) v.removeAttribute('poster');
      v.style.background = '#000';
      if (!v.paused && v.currentTime > 0.05 && v.readyState >= 3) {
        v.classList.add('soniqra-live');
      }
      // Size bug after rotating (20061): the video element kept its
      // landscape box, small and centred inside the portrait player
      // while the controls spanned full width. If the picture is
      // much narrower than its player, stretch the element back to
      // the full player box (contain: no distortion).
      var playerEl = document.querySelector(
        '.html5-video-player,#player,ytm-player,.player-container');
      if (playerEl) {
        var pr2 = playerEl.getBoundingClientRect();
        var vr = v.getBoundingClientRect();
        if (pr2.width > 0 && vr.width > 0 && vr.width < pr2.width * 0.92) {
          v.style.setProperty('width', '100%', 'important');
          v.style.setProperty('height', '100%', 'important');
          v.style.setProperty('left', '0', 'important');
          v.style.setProperty('top', '0', 'important');
          v.style.setProperty('object-fit', 'contain', 'important');
        }
      }
      // Autoplay help only at the start. Forcing play forever fought
      // every pause (native tap, download banner, audio focus) and
      // the video paused/resumed in an infinite cycle (20041).
      if (v.paused && !window.__soniqraUserPaused &&
          (Date.now() - startedAt < 20000 || window.__soniqraWasPlaying)) {
        var pr = v.play(); if (pr) pr.catch(function(){});
      }
    });
  }
  fix();
  // Fast only while the player is starting; after that a slow safety
  // pass is enough and the page stops competing with the video.
  (function loop(){
    fix();
    setTimeout(loop, Date.now() - startedAt < 20000 ? 350 : 1500);
  })();
})();
"""

// Shorts: never hide or pin the player or its buttons (that broke
// YouTube's own buttons into a double layer); only unmute, play, and
// hide YouTube's bottom pivot bar (Principal/Shorts/Suscripciones/Tu),
// which SONIQRA's own sidebar/bottom navigation replaces.
private const val UNMUTE_ONLY_JS = """
(function(){
  if (window.__soniqraUnmute) return;
  window.__soniqraUnmute = 1;
  if (!window.__soniqraUserActionWatch) {
    window.__soniqraUserActionWatch = 1;
    ['touchend','click','keydown'].forEach(function(ev){
      document.addEventListener(ev, function(){
        window.__soniqraLastUserAction = Date.now();
      }, true);
    });
  }
  // The Short on screen is the one whose centre is closest to the
  // viewport centre. Only that one may sound: playing every <video>
  // (20051) kept the previous Short audible after stepping down, and
  // the new one arrived paused (Guille, 20052 list).
  window.__soniqraVisibleVideo = function(){
    var best = null, bestDist = 1e9;
    document.querySelectorAll('video').forEach(function(v){
      var r = v.getBoundingClientRect();
      if (r.height < 40) return;
      var d = Math.abs((r.top + r.bottom) / 2 - window.innerHeight / 2);
      if (d < bestDist) { bestDist = d; best = v; }
    });
    return best;
  };
  function fix(){
    if (document.head && !document.getElementById('soniqra-nopivot')) {
      var css = document.createElement('style');
      css.id = 'soniqra-nopivot';
      css.textContent = 'ytm-pivot-bar-renderer{display:none!important}';
      document.head.appendChild(css);
    }
    var unmute = document.querySelector(
      '.ytp-unmute, button[aria-label*="Activar sonido" i], ' +
      'button[aria-label*="Unmute" i], button[aria-label*="sonido" i]');
    if (unmute) unmute.click();
    var visible = window.__soniqraVisibleVideo();
    document.querySelectorAll('video').forEach(function(v){
      if (!v.__soniqraPauseWatch) {
        v.__soniqraPauseWatch = 1;
        v.addEventListener('playing', function(){
          window.__soniqraWasPlaying = 1;
          if (v === window.__soniqraVisibleVideo()) {
            window.__soniqraUserPaused = false;
          }
        });
        v.addEventListener('pause', function(){
          // Only the visible Short's explicit pause is the user's;
          // off-screen ones are paused by us / by the feed, and a
          // rotation pause has no user action before it (20061).
          if (window.__soniqraWasPlaying && !window.__soniqraInAd &&
              !v.ended && v === window.__soniqraVisibleVideo()) {
            window.__soniqraUserPaused =
              Date.now() - (window.__soniqraLastUserAction || 0) < 1200;
          }
        });
      }
      if (window.__soniqraInAd) return;
      if (v !== visible) {
        if (!v.paused) v.pause();
        return;
      }
      if (v.muted) v.muted = false;
      if (v.volume < 1) v.volume = 1;
      if (v.paused && !window.__soniqraUserPaused) {
        var pr = v.play(); if (pr) pr.catch(function(){});
      }
    });
  }
  fix();
  setInterval(fix, 700);
})();
"""

/**
 * Bridge for the left stick in Shorts: generic motion never reaches
 * Compose key handling, so MainActivity forwards it here while the
 * Shorts layer is on screen. Handler receives +1 (next) / -1 (previous).
 */
internal object SoniqraShortsGamepad {
    var handler: ((Int) -> Unit)? = null
    var webView: WebView? = null
    private var armed = true

    fun onMotion(event: android.view.MotionEvent): Boolean {
        val h = handler ?: return false
        if (event.action != android.view.MotionEvent.ACTION_MOVE) return false
        val y = event.getAxisValue(android.view.MotionEvent.AXIS_Y)
        val hat = event.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y)
        val value = if (kotlin.math.abs(hat) > kotlin.math.abs(y)) hat else y
        if (kotlin.math.abs(value) < 0.35f) { armed = true; return false }
        if (!armed) return true
        armed = false
        h(if (value > 0) 1 else -1)
        return true
    }
}

// Next/previous Short: scroll YouTube's own feed container by one
// screen; fall back to arrow keys the page understands.
private const val SHORTS_STEP_JS = """
(function(){
  var dir = %DIR%;
  window.__soniqraUserPaused = false;
  // Pause the outgoing Short before moving: it must not keep
  // sounding under the next one (20052).
  document.querySelectorAll('video').forEach(function(v){ v.pause(); });
  var v = document.querySelector('video');
  var el = v;
  while (el && el !== document.body) {
    if (el.scrollHeight > el.clientHeight + 40 &&
        getComputedStyle(el).overflowY !== 'visible') break;
    el = el.parentElement;
  }
  if (el && el !== document.body) {
    el.scrollBy({top: dir * el.clientHeight, behavior: 'smooth'});
  } else {
    window.scrollBy({top: dir * window.innerHeight, behavior: 'smooth'});
    document.dispatchEvent(new KeyboardEvent('keydown',
      {key: dir > 0 ? 'ArrowDown' : 'ArrowUp', bubbles: true}));
  }
  // Once the scroll lands, play the Short now on screen (and only
  // that one); retry a few times while the feed settles/loads.
  var tries = 0;
  (function playVisible(){
    tries++;
    var visible = window.__soniqraVisibleVideo
      ? window.__soniqraVisibleVideo() : null;
    document.querySelectorAll('video').forEach(function(x){
      if (x !== visible && !x.paused) x.pause();
    });
    if (visible) {
      visible.muted = false;
      if (visible.volume < 1) visible.volume = 1;
      if (visible.paused) {
        var pr = visible.play(); if (pr) pr.catch(function(){});
      }
      if (!visible.paused) return;
    }
    if (tries < 8) setTimeout(playVisible, 300);
  })();
})();
"""

private const val SHORTS_TOGGLE_JS = """
(function(){
  var v = window.__soniqraVisibleVideo
    ? window.__soniqraVisibleVideo()
    : document.querySelector('video');
  if (!v) return;
  if (v.paused) {
    window.__soniqraUserPaused = false;
    var pr = v.play(); if (pr) pr.catch(function(){});
  } else {
    window.__soniqraUserPaused = true;
    window.__soniqraLastUserAction = Date.now();
    v.pause();
  }
})();
"""

// Rotation / re-attach (20061): force the page to relayout at the
// new box size, correct a video element left at the old orientation's
// size (small and centred), and resume playback that the rotation
// paused. An explicit user pause before rotating is respected:
// __soniqraUserPaused is only set by real user actions now.
private const val RESIZE_RESUME_JS = """
(function(){
  function fix(){
    try { window.dispatchEvent(new Event('resize')); } catch (e) {}
    try { window.dispatchEvent(new Event('orientationchange')); } catch (e) {}
    if (window.scrollY > 0) window.scrollTo(0, 0);
    document.documentElement.style.background = '#000';
    if (document.body) document.body.style.background = '#000';
    var shorts = location.pathname.indexOf('/shorts/') >= 0;
    var playerEl = document.querySelector(
      '.html5-video-player,#player,ytm-player,.player-container');
    if (playerEl && !shorts) {
      playerEl.style.setProperty('width', '100%', 'important');
      playerEl.style.setProperty('max-width', '100%', 'important');
    }
    document.querySelectorAll('video').forEach(function(v){
      if (!shorts && playerEl) {
        var pr = playerEl.getBoundingClientRect();
        var vr = v.getBoundingClientRect();
        if (pr.width > 0 && vr.width > 0 && vr.width < pr.width * 0.92) {
          v.style.setProperty('width', '100%', 'important');
          v.style.setProperty('height', '100%', 'important');
          v.style.setProperty('left', '0', 'important');
          v.style.setProperty('top', '0', 'important');
          v.style.setProperty('object-fit', 'contain', 'important');
        }
      }
      if (v.paused && !window.__soniqraUserPaused &&
          window.__soniqraWasPlaying && !v.ended &&
          !window.__soniqraInAd) {
        var p = v.play(); if (p) p.catch(function(){});
      }
    });
  }
  fix();
  setTimeout(fix, 300);
  setTimeout(fix, 800);
  setTimeout(fix, 1600);
})();
"""

// Click YouTube's own native buttons: like / comment / share / channel.
private const val SHORTS_CLICK_JS = """
(function(){
  var what = '%WHAT%';
  var sels = {
    like: ['button[aria-label*="Me gusta" i]:not([aria-label*="No me" i])',
           'button[aria-label*="Like" i]:not([aria-label*="Dislike" i])',
           'like-button-view-model button', 'ytm-like-button-renderer button'],
    comment: ['button[aria-label*="Comentario" i]',
              'button[aria-label*="Comment" i]'],
    share: ['button[aria-label*="Compartir" i]',
            'button[aria-label*="Share" i]'],
    channel: ['a[href*="/@"]', 'a[href*="/channel/"]']
  }[what] || [];
  for (var i = 0; i < sels.length; i++) {
    var els = document.querySelectorAll(sels[i]);
    for (var j = 0; j < els.length; j++) {
      var r = els[j].getBoundingClientRect();
      if (r.width > 0 && r.height > 0 && r.bottom > 0 &&
          r.top < window.innerHeight) { els[j].click(); return; }
    }
  }
})();
"""

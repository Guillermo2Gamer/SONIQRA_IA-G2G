package dev.sfg.orchard.mobile.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.sfg.orchard.mobile.ui.components.rememberGamepadConnected
import dev.sfg.orchard.mobile.ui.components.soniqraFocus
import dev.sfg.orchard.mobile.ui.components.tr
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
    if (shorts) {
        LaunchedEffect(gamepadConnected) {
            if (gamepadConnected) runCatching { focusRequester.requestFocus() }
        }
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
            }
        }
    }
    Box(
        modifier
            .then(if (shorts) Modifier else Modifier.clip(RoundedCornerShape(14.dp)))
            .background(Color.Black)
            .then(
                if (true) Modifier
                    .onPreviewKeyEvent { event ->
                        event.type == KeyEventType.KeyDown && shortsKey(event.key)
                    }
                    .focusRequester(focusRequester)
                    .onFocusChanged { shortsFocused = it.hasFocus }
                    .focusable()
                    .then(
                        if (shortsFocused && gamepadConnected) {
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

                        override fun onPageStarted(
                            view: WebView?,
                            url: String?,
                            favicon: android.graphics.Bitmap?,
                        ) {
                            view?.evaluateJavascript(
                                if (shorts) UNMUTE_ONLY_JS else FILL_AND_UNMUTE_JS, null,
                            )
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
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
                    tag = videoId
                    loadWatchPage(videoId, shorts)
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
        // Always-visible fullscreen, above the page control bar.
        // Shorts keep only YouTube's own buttons: none of ours.
        if (!shorts) Box(
            Modifier.align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 48.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .soniqraFocus(CircleShape)
                .clickable {
                    webView?.evaluateJavascript(FULLSCREEN_JS, null)
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Fullscreen,
                contentDescription = tr("Pantalla completa", "Full screen"),
                tint = Color.White,
                modifier = Modifier.size(23.dp),
            )
        }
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
        return view
    }

    fun park(view: WebView) {
        view.evaluateJavascript(
            "document.querySelectorAll('video').forEach(function(v){v.pause();});",
            null,
        )
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        if (parked == null) parked = view else view.destroy()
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

// CSS-only cleanup plus unmute/play. Never hide siblings or pin the
// player: 20037 did that and the picture went black while the sound
// kept playing. Runs on an interval because the page builds the
// player after load and re-mutes on some transitions.
private const val FILL_AND_UNMUTE_JS = """
(function(){
  if (window.__soniqraFill) return;
  window.__soniqraFill = 1;
  function style(){
    if (!document.head) return;
    if (document.getElementById('soniqra-css')) return;
    var css = document.createElement('style');
    css.id = 'soniqra-css';
    css.textContent =
      'html,body{margin:0!important;padding:0!important;background:#000!important;overflow-x:hidden!important}' +
      'ytm-mobile-topbar-renderer,ytm-pivot-bar-renderer,#header-bar{display:none!important}';
    document.head.appendChild(css);
  }
  function fix(){
    style();
    if (window.scrollY > 0) window.scrollTo(0, 0);
    var unmute = document.querySelector(
      '.ytp-unmute, button[aria-label*="Activar sonido" i], ' +
      'button[aria-label*="Unmute" i], button[aria-label*="sonido" i]');
    if (unmute) unmute.click();
    document.querySelectorAll('video').forEach(function(v){
      if (v.muted) v.muted = false;
      if (v.volume < 1) v.volume = 1;
      if (v.paused) { var pr = v.play(); if (pr) pr.catch(function(){}); }
    });
  }
  fix();
  setInterval(fix, 700);
})();
"""

private const val FULLSCREEN_JS = """
(function(){
  var b = document.querySelector(
    '.ytp-fullscreen-button, button[aria-label*="pantalla completa" i], ' +
    'button[aria-label*="full screen" i], button[aria-label*="Fullscreen" i]');
  if (b) { b.click(); return; }
  var v = document.querySelector('video');
  var p = document.querySelector('#player-container-id') ||
          document.querySelector('.html5-video-player') || v;
  if (p && p.requestFullscreen) p.requestFullscreen();
  else if (v && v.webkitEnterFullscreen) v.webkitEnterFullscreen();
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
    document.querySelectorAll('video').forEach(function(v){
      if (v.muted) v.muted = false;
      if (v.volume < 1) v.volume = 1;
      if (v.paused && !window.__soniqraUserPaused) {
        var pr = v.play(); if (pr) pr.catch(function(){});
      }
    });
  }
  fix();
  setInterval(fix, 900);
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
})();
"""

private const val SHORTS_TOGGLE_JS = """
(function(){
  var v = document.querySelector('video');
  if (!v) return;
  if (v.paused) {
    window.__soniqraUserPaused = false;
    var pr = v.play(); if (pr) pr.catch(function(){});
  } else {
    window.__soniqraUserPaused = true;
    v.pause();
  }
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

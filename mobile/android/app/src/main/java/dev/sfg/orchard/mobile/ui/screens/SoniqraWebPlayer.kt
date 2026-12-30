package dev.sfg.orchard.mobile.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.sfg.orchard.mobile.ui.components.soniqraFocus
import dev.sfg.orchard.mobile.ui.components.tr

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
) {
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
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                SoniqraWebWarm.take(context).apply {
                    // Inject as soon as navigation starts, not only on
                    // page-finished: the script polls for the player,
                    // so unmute/fill land seconds earlier.
                    webViewClient = object : WebViewClient() {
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
        }
}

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
      'ytm-mobile-topbar-renderer,ytm-pivot-bar-renderer,#header-bar{display:none!important}' +
      '#player-container-id,.player-container{margin:0!important;padding:0!important;' +
      'width:100%!important;max-width:100%!important;background:#000!important}' +
      '.html5-video-player{width:100%!important;height:100%!important;background:#000!important}' +
      'video{width:100%!important;height:100%!important;object-fit:contain!important;background:#000!important}';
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
  setInterval(fix, 400);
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

// Shorts: never hide or pin anything (that broke YouTube's own
// buttons into a double layer); only unmute and play.
private const val UNMUTE_ONLY_JS = """
(function(){
  if (window.__soniqraUnmute) return;
  window.__soniqraUnmute = 1;
  function fix(){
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
  setInterval(fix, 900);
})();
"""

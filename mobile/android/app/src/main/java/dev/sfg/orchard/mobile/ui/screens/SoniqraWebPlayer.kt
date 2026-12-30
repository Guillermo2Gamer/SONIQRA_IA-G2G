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
 * with the account session. Page chrome around the player is hidden
 * and the player fills the whole box, so no small video with strips.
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
            webView?.let {
                it.loadUrl("about:blank")
                it.destroy()
            }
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
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            view?.evaluateJavascript(if (shorts) UNMUTE_ONLY_JS else FILL_AND_UNMUTE_JS, null)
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

// Hide everything that is not an ancestor of the player, pin the
// player to the viewport, and keep it unmuted and playing. Runs on
// an interval because the page builds the player after load and
// re-mutes on some transitions.
private const val FILL_AND_UNMUTE_JS = """
(function(){
  if (window.__soniqraFill) return;
  window.__soniqraFill = 1;
  var css = document.createElement('style');
  css.textContent =
    'html,body{margin:0!important;padding:0!important;background:#000!important;overflow:hidden!important}' +
    '#player-container-id,.player-container{position:fixed!important;inset:0!important;' +
    'width:100vw!important;height:100vh!important;max-height:100vh!important;z-index:9999!important;background:#000!important}' +
    '.html5-video-player{width:100%!important;height:100%!important;background:#000!important}' +
    'video{width:100%!important;height:100%!important;object-fit:contain!important;background:#000!important}';
  document.head.appendChild(css);
  function fix(){
    var p = document.querySelector('#player-container-id') ||
            document.querySelector('.html5-video-player');
    if (p) {
      var el = p;
      while (el && el !== document.body) {
        var parent = el.parentElement;
        if (!parent) break;
        for (var i = 0; i < parent.children.length; i++) {
          var c = parent.children[i];
          if (c !== el) c.style.display = 'none';
        }
        el = parent;
      }
    }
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

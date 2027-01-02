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

package dev.sfg.orchard.connect.app

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.view.WindowManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sfg.orchard.mobile.app.OrchardApp
import dev.sfg.orchard.mobile.app.OrchardViewModel
import dev.sfg.orchard.mobile.auth.OrchardAccountService
import dev.sfg.orchard.mobile.ui.theme.OrchardTheme

/** Thin Android entry point; app behavior lives in repositories and state holders. */
class MainActivity : FragmentActivity() {
    private val viewModel by viewModels<OrchardViewModel>()
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Media3 remains usable in-app if the user declines notifications. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dev.sfg.orchard.mobile.discord.DiscordNative.attach(this)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes.layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        hideSystemStatusBar()
        // Ask for the panel's highest refresh rate at the current
        // resolution so scroll and animations can use every hertz
        // the phone offers instead of settling at 60.
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val modes = display?.supportedModes.orEmpty()
                val current = display?.mode
                val best = modes
                    .filter { current == null ||
                        (it.physicalWidth == current.physicalWidth &&
                            it.physicalHeight == current.physicalHeight) }
                    .maxByOrNull { it.refreshRate }
                if (best != null) {
                    val attrs = window.attributes
                    attrs.preferredDisplayModeId = best.modeId
                    attrs.preferredRefreshRate = best.refreshRate
                    window.attributes = attrs
                }
            }
        }
        runCatching {
            com.google.android.gms.cast.framework.CastContext.getSharedInstance(this)
        }
        handleIntent(intent)
        requestNotificationPermission()
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            OrchardTheme(useSystemColors = settings.useSystemColors, themeAccentArgb = settings.themeAccentArgb) {
                OrchardApp(viewModel)
            }
        }
    }

    // Background video (20052): leaving/minimising while a SONIQRA video
    // plays drops into picture-in-picture instead of pausing it, so the
    // picture and sound keep going over other apps. Music already has
    // its own foreground service; this is only the video player.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // 20061: any open video (native or web fallback) goes to PiP
        // when switching apps; gating on "already playing" lost the
        // video whenever the page had paused itself (rotation).
        if (Build.VERSION.SDK_INT >= 26 &&
            (dev.sfg.orchard.mobile.ui.screens.soniqraVideoPlaying() ||
                dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState
                    .playingId.value != null ||
                dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive())
        ) {
            runCatching {
                val builder = android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(android.util.Rational(16, 9))
                dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState
                    .pipBounds?.let { builder.setSourceRectHint(it) }
                if (Build.VERSION.SDK_INT >= 31) {
                    builder.setAutoEnterEnabled(true)
                    builder.setSeamlessResizeEnabled(true)
                }
                enterPictureInPictureMode(builder.build())
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.inPip.value =
            isInPictureInPictureMode
        if (!isInPictureInPictureMode) hideSystemStatusBar()
    }

    override fun onPause() {
        super.onPause()
        // Background playback (20055): keep the web player alive and
        // playing when minimised / PiP / screen off, unless the user
        // paused it. Native playback is kept by its foreground
        // service; this is the YouTube web fallback.
        if (dev.sfg.orchard.mobile.ui.screens.soniqraVideoPlaying()) {
            // 20057: service from the activity too; the composition
            // loop stops when paused, so background sound died.
            dev.sfg.orchard.mobile.playback.SoniqraVideoService
                .setActive(this, true)
            runCatching {
                dev.sfg.orchard.mobile.ui.screens.SoniqraWebWarm.active?.apply {
                    onResume()
                    evaluateJavascript(
                        "(function(){document.querySelectorAll('video')" +
                            ".forEach(function(v){if(v.paused&&" +
                            "!window.__soniqraUserPaused){" +
                            "var p=v.play();if(p)p.catch(function(){});}});})()",
                        null,
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching {
                    setPictureInPictureParams(
                        android.app.PictureInPictureParams.Builder()
                            .setAspectRatio(android.util.Rational(16, 9))
                            .setAutoEnterEnabled(true)
                            .setSeamlessResizeEnabled(true)
                            .build(),
                    )
                }
            }
        }
    }

    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        // Left stick / hat in Shorts: previous/next Short. The handler is
        // only registered while the Shorts layer is on screen.
        if (dev.sfg.orchard.mobile.ui.screens.SoniqraShortsGamepad.onMotion(event)) return true
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemStatusBar()
    }

    private fun hideSystemStatusBar() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            // Assistant sends the spoken words as the query, and narrows them into the focus
            // extras when it recognised a specific artist or album. An empty query is the
            // documented "just play something" request.
            val query = intent.getStringExtra(SearchManager.QUERY).orEmpty().ifBlank {
                listOfNotNull(
                    intent.getStringExtra(MediaStore.EXTRA_MEDIA_TITLE),
                    intent.getStringExtra(MediaStore.EXTRA_MEDIA_ARTIST),
                    intent.getStringExtra(MediaStore.EXTRA_MEDIA_ALBUM),
                ).joinToString(" ")
            }
            viewModel.playFromSearch(query)
            return
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            if (sharedText.isNotBlank()) {
                viewModel.handleIncomingLink(sharedText)
            }
            return
        }

        val uri = intent.data
        val dataString = uri?.toString().orEmpty()
        if (dataString.isBlank()) return
        if (uri?.scheme == packageName && uri.host == "account" && uri.path == "/callback") {
            OrchardAccountService.get(this).handleAuthCallback(uri)
            return
        }
        viewModel.handleIncomingLink(dataString)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

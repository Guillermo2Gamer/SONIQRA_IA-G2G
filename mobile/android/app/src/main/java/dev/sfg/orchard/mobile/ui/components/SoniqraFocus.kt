package dev.sfg.orchard.mobile.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

/**
 * Gamepad / D-pad focus ring: thick white border plus accent fill, growing
 * with a soft spring so moving with the controller feels fluid instead of
 * snapping. Always obvious what the controller is pointing at; touch use is
 * unchanged. Place before clickable/selectable in the modifier chain.
 */
@Composable
fun Modifier.soniqraFocus(shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val progress by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "SoniqraFocus",
    )
    return this
        .onFocusChanged { focused = it.hasFocus }
        .then(
            if (progress > 0.01f) {
                Modifier
                    .zIndex(10f)
                    .graphicsLayer {
                        val scale = 1f + 0.05f * progress
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(accent.copy(alpha = 0.38f * progress), shape)
                    .border((5f * progress).dp, Color.White.copy(alpha = progress), shape)
            } else {
                Modifier
            }
        )
}

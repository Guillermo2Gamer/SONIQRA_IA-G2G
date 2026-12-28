package dev.sfg.orchard.mobile.ui.components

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

/**
 * Gamepad / D-pad focus ring: thick accent border plus a light fill, so it is
 * always obvious what the controller is pointing at. Touch use is unchanged.
 * Place before clickable/selectable in the modifier chain.
 */
@Composable
fun Modifier.soniqraFocus(shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    return this
        .onFocusChanged { focused = it.hasFocus }
        .then(
            if (focused) {
                Modifier
                    .zIndex(10f)
                    .graphicsLayer { scaleX = 1.05f; scaleY = 1.05f }
                    .background(accent.copy(alpha = 0.38f), shape)
                    .border(5.dp, Color.White, shape)
            } else {
                Modifier
            }
        )
}

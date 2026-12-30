package dev.sfg.orchard.mobile.ui.components

import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

/** True while a gamepad / D-pad controller is connected. */
@Composable
fun rememberGamepadConnected(): Boolean {
    val context = LocalContext.current
    var connected by remember { mutableStateOf(hasGamepad()) }
    DisposableEffect(context) {
        val manager = context.getSystemService(InputManager::class.java)
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { connected = hasGamepad() }
            override fun onInputDeviceRemoved(deviceId: Int) { connected = hasGamepad() }
            override fun onInputDeviceChanged(deviceId: Int) { connected = hasGamepad() }
        }
        manager?.registerInputDeviceListener(listener, null)
        connected = hasGamepad()
        onDispose { manager?.unregisterInputDeviceListener(listener) }
    }
    return connected
}

/**
 * Only a real, physically connected controller counts: virtual devices and
 * keyboards that merely report a D-pad source must not bring the labels up.
 */
fun hasGamepad(): Boolean = InputDevice.getDeviceIds().any { id ->
    val device = InputDevice.getDevice(id) ?: return@any false
    if (device.isVirtual) return@any false
    val sources = device.sources
    val isGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
    val isJoystick = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    (isGamepad || isJoystick) && device.motionRanges.isNotEmpty()
}

/**
 * Tiny labels saying what each controller button does, shown only while a
 * gamepad is connected so touch use stays clean.
 */
@Composable
fun GamepadHintBar(modifier: Modifier = Modifier, shorts: Boolean = false) {
    val connected = rememberGamepadConnected()
    AnimatedVisibility(
        visible = connected,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        val accent = LocalAccent.current
        Row(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (shorts) {
                Hint("✚/stick", "Short", accent)
                Hint("A", "Pausa", accent)
                Hint("AA", "Me gusta", accent)
                Hint("X", "Comentarios", accent)
                Hint("Y", "Canal", accent)
                Hint("Select", "Compartir", accent)
                Hint("B", "Atrás", accent)
            } else {
                Hint("✚", "Moverse", accent)
                Hint("A", "Seleccionar", accent)
                Hint("B", "Atrás", accent)
                Hint("X", "Play/Pausa", accent)
                Hint("Y", "Buscar", accent)
                Hint("LB/RB", "Pestañas", accent)
            }
        }
    }
}

@Composable
private fun Hint(button: String, label: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            button,
            color = Color.Black,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(accent)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
        Text(label, color = Color.White.copy(alpha = 0.88f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

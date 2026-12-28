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

package dev.sfg.orchard.mobile.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import dev.sfg.orchard.mobile.ui.motion.riseIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MultipleStop
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.sfg.orchard.mobile.auth.AuthState
import dev.sfg.orchard.mobile.model.AudioQuality
import dev.sfg.orchard.mobile.model.LocalQobuzLinked
import dev.sfg.orchard.mobile.model.audioQualityOptions
import dev.sfg.orchard.mobile.model.visibleAudioQuality
import dev.sfg.orchard.mobile.model.OrchardSettings
import dev.sfg.orchard.mobile.ui.theme.CanopyColors
import dev.sfg.orchard.mobile.ui.theme.LocalAccent
import dev.sfg.orchard.mobile.ui.theme.SoniqraThemePresets
import androidx.compose.ui.graphics.toArgb
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun WelcomeHeroHeader() {
    // The badge breathes while the walkthrough is open; first impressions deserve a pulse.
    val breath = rememberInfiniteTransition(label = "WelcomeBreath").animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "BadgeScale",
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .riseIn(fromScale = 0.4f)
                .graphicsLayer {
                    scaleX = breath.value
                    scaleY = breath.value
                }
                .size(72.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            LocalAccent.current.copy(alpha = 0.35f),
                            LocalAccent.current.copy(alpha = 0.08f),
                        ),
                    ),
                )
                .border(1.5.dp, LocalAccent.current.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = LocalAccent.current,
                modifier = Modifier.size(38.dp),
            )
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = "Bienvenido a SONIQRA IA",
            style = MaterialTheme.typography.headlineLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
            ),
            color = CanopyColors.Text,
            textAlign = TextAlign.Center,
            modifier = Modifier.riseIn(1),
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = "Personaliza tu sonido, tus visuales y tu música",
            style = MaterialTheme.typography.bodyLarge,
            color = CanopyColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp).riseIn(2),
        )
    }
}

@Composable
internal fun WelcomeAuthSection(
    auth: AuthState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    WelcomeSectionCard(
        title = "Cuenta de YouTube Music",
        subtitle = "Conéctala para sincronizar tu biblioteca, me gusta y recomendaciones",
    ) {
        val isSignedIn = auth is AuthState.SignedIn
        val avatarUrl = (auth as? AuthState.SignedIn)?.avatarUrl.orEmpty()
        val displayName = (auth as? AuthState.SignedIn)?.displayName.orEmpty().ifBlank { "YouTube Music" }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(LocalAccent.current.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                if (avatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        if (isSignedIn) Icons.Rounded.CheckCircle else Icons.Rounded.Person,
                        contentDescription = null,
                        tint = LocalAccent.current,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isSignedIn) displayName else "No conectado",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = CanopyColors.Text,
                )
                Text(
                    text = if (isSignedIn) "Sesión iniciada, listo para escuchar" else "Modo invitado activo",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSignedIn) LocalAccent.current else CanopyColors.Muted,
                )
            }
        }

        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (isSignedIn) {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Text("Cerrar sesión / Cambiar cuenta", color = CanopyColors.Danger)
                }
            } else {
                Button(
                    onClick = onSignIn,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LocalAccent.current,
                        contentColor = Color.Black,
                    ),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text("Iniciar sesión con YouTube Music", fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun WelcomeVisualsSection(
    settings: OrchardSettings,
    onUpdateSettings: (OrchardSettings) -> Unit,
) {
    WelcomeSectionCard(
        title = "Visuales y apariencia",
        subtitle = "Personaliza la luz ambiental, el vidrio y el color del tema",
    ) {
        WelcomeToggleRow(
            icon = Icons.Rounded.Gradient,
            title = "Fondo animado",
            subtitle = "Colores de la portada flotando detrás de la app",
            checked = settings.animatedBackground,
            onChecked = { onUpdateSettings(settings.copy(animatedBackground = it)) },
        )
        WelcomeDivider()
        WelcomeToggleRow(
            icon = Icons.Rounded.Image,
            title = "Portadas animadas",
            subtitle = "Portadas en movimiento en canciones compatibles",
            checked = settings.animatedArtwork,
            onChecked = { onUpdateSettings(settings.copy(animatedArtwork = it)) },
        )
        WelcomeDivider()
        WelcomeToggleRow(
            icon = Icons.Rounded.Palette,
            title = "Colores del sistema",
            subtitle = "Usa los colores de tu fondo de pantalla",
            checked = settings.useSystemColors,
            onChecked = { onUpdateSettings(settings.copy(useSystemColors = it, themeAccentArgb = if (it) 0 else settings.themeAccentArgb)) },
        )
        WelcomeDivider()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Cambiar tema", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = CanopyColors.Text)
            Text("Elige el color de SONIQRA; el vidrio se tiñe con él", style = MaterialTheme.typography.bodySmall, color = CanopyColors.Muted)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                SoniqraThemePresets.dropLast(1).forEach { (name, color) ->
                    val selected = settings.themeAccentArgb == color.toArgb()
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(color, CircleShape)
                            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.35f), CircleShape)
                            .clickable { onUpdateSettings(settings.copy(themeAccentArgb = color.toArgb(), useSystemColors = false)) },
                    )
                }
                Box(
                    Modifier.size(34.dp).clip(CircleShape)
                        .background(Brush.sweepGradient(listOf(Color(0xFFFF2D78), Color(0xFFFF8A3D), Color(0xFFFFC94D), Color(0xFF1ED760), Color(0xFF00E5FF), Color(0xFF8B46FF), Color(0xFFFF2D78))), CircleShape)
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Palette, contentDescription = "Rueda de colores", tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            SoniqraColourWheel(settings, onUpdateSettings)
        }
    }
}

@Composable
private fun SoniqraColourWheel(settings: OrchardSettings, onUpdateSettings: (OrchardSettings) -> Unit) {
    val selected = settings.themeAccentArgb
    val initial = remember(selected) {
        if (selected != 0) FloatArray(3).also { android.graphics.Color.colorToHSV(selected, it) }
        else floatArrayOf(330f, 0.85f, 1f)
    }
    var hue by remember(selected) { mutableFloatStateOf(initial[0]) }
    var saturation by remember(selected) { mutableFloatStateOf(initial[1].coerceIn(0.15f, 1f)) }
    var brightness by remember(selected) { mutableFloatStateOf(initial[2].coerceIn(0.35f, 1f)) }
    var wheelOpen by remember { mutableStateOf(true) }
    val current = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    fun apply(h: Float = hue, sat: Float = saturation, bri: Float = brightness) {
        onUpdateSettings(settings.copy(themeAccentArgb = android.graphics.Color.HSVToColor(floatArrayOf(h, sat, bri)), useSystemColors = false))
    }
    fun pick(offset: Offset, sizePx: Float) {
        val dx = offset.x - sizePx / 2f
        val dy = offset.y - sizePx / 2f
        var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (deg < 0f) deg += 360f
        hue = deg
        apply(h = deg)
    }
    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = { wheelOpen = !wheelOpen },
            colors = ButtonDefaults.buttonColors(containerColor = current, contentColor = Color.White),
            shape = RoundedCornerShape(50),
        ) {
            Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Rueda", fontWeight = FontWeight.Bold)
        }
        Column {
            Text("Tu color", color = CanopyColors.Text, fontWeight = FontWeight.Bold)
            Text("#%06X".format(current.toArgb() and 0xFFFFFF), color = CanopyColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    if (wheelOpen) {
        Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.size(230.dp)
                    .pointerInput(Unit) { detectTapGestures { pick(it, size.width.toFloat()) } }
                    .pointerInput(Unit) { detectDragGestures { change, _ -> pick(change.position, size.width.toFloat()) } },
            ) {
                val ring = size.minDimension * 0.17f
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red),
                    ),
                    radius = size.minDimension / 2f - ring / 2f,
                    style = Stroke(width = ring),
                )
                val rad = Math.toRadians(hue.toDouble())
                val r = size.minDimension / 2f - ring / 2f
                val thumb = Offset(center.x + (cos(rad) * r).toFloat(), center.y + (sin(rad) * r).toFloat())
                drawCircle(Color.White, radius = ring * 0.42f, center = thumb)
                drawCircle(current, radius = ring * 0.30f, center = thumb)
            }
            Box(
                Modifier.size(92.dp).clip(CircleShape).background(current, CircleShape)
                    .border(3.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("#%06X".format(current.toArgb() and 0xFFFFFF), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        Text("Brillo", color = CanopyColors.Text, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
        Slider(
            value = brightness,
            onValueChange = { brightness = it; apply(bri = it) },
            valueRange = 0.35f..1f,
            colors = SliderDefaults.colors(thumbColor = current, activeTrackColor = current, inactiveTrackColor = Color.White.copy(alpha = 0.20f)),
        )
        Text("Intensidad", color = CanopyColors.Text, fontWeight = FontWeight.Bold)
        Slider(
            value = saturation,
            onValueChange = { saturation = it; apply(sat = it) },
            valueRange = 0.15f..1f,
            colors = SliderDefaults.colors(thumbColor = current, activeTrackColor = current, inactiveTrackColor = Color.White.copy(alpha = 0.20f)),
        )
    }
}

@Composable
internal fun WelcomeCrossfadeSection(
    settings: OrchardSettings,
    onUpdateSettings: (OrchardSettings) -> Unit,
) {
    WelcomeSectionCard(
        title = "Crossfade y transiciones",
        subtitle = "Mezcla suave entre canciones",
    ) {
        WelcomeToggleRow(
            icon = Icons.Rounded.MultipleStop,
            title = "Reproducción con crossfade",
            subtitle = if (settings.crossfadeEnabled) "Las canciones se mezclan por ${settings.crossfadeSeconds}s" else "Transición suave entre canciones",
            checked = settings.crossfadeEnabled,
            onChecked = { onUpdateSettings(settings.copy(crossfadeEnabled = it)) },
        )

        AnimatedVisibility(visible = settings.crossfadeEnabled) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Duración",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = CanopyColors.Text,
                    )
                    Text(
                        "${settings.crossfadeSeconds} segundos",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = LocalAccent.current,
                    )
                }

                Slider(
                    value = settings.crossfadeSeconds.toFloat(),
                    onValueChange = { onUpdateSettings(settings.copy(crossfadeSeconds = it.roundToInt())) },
                    valueRange = OrchardSettings.MIN_CROSSFADE_SECONDS.toFloat()..OrchardSettings.MAX_CROSSFADE_SECONDS.toFloat(),
                    steps = OrchardSettings.MAX_CROSSFADE_SECONDS - OrchardSettings.MIN_CROSSFADE_SECONDS - 1,
                    colors = SliderDefaults.colors(
                        thumbColor = LocalAccent.current,
                        activeTrackColor = LocalAccent.current,
                        inactiveTrackColor = CanopyColors.Canvas,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    "Tipo de transición",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = CanopyColors.Text,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CanopyColors.Canvas, RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val smart = settings.smartCrossfade
                    WelcomeOptionChip(
                        title = "Mezcla adaptativa",
                        subtitle = "Empalme al ritmo",
                        icon = Icons.Rounded.AutoAwesome,
                        selected = smart,
                        modifier = Modifier.weight(1f),
                        onClick = { onUpdateSettings(settings.copy(smartCrossfade = true)) },
                    )
                    WelcomeOptionChip(
                        title = "Estándar",
                        subtitle = "Volumen lineal",
                        icon = Icons.Rounded.GraphicEq,
                        selected = !smart,
                        modifier = Modifier.weight(1f),
                        onClick = { onUpdateSettings(settings.copy(smartCrossfade = false)) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun WelcomeQualityAndStorageSection(
    settings: OrchardSettings,
    onUpdateSettings: (OrchardSettings) -> Unit,
) {
    val atmosAvailable = appleAtmosQualityAvailable(settings)
    val linked = LocalQobuzLinked.current
    val quality = visibleAudioQuality(settings.audioQuality, atmosAvailable, linked)
    WelcomeSectionCard(
        title = "Calidad de audio y caché",
        subtitle = "Calidad de reproducción y límite sin conexión",
    ) {
        WelcomeToggleRow(
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            title = "Volumen exponencial",
            subtitle = "Control más fino a volumen bajo con los botones",
            checked = settings.exponentialVolumeEnabled,
            onChecked = { onUpdateSettings(settings.copy(exponentialVolumeEnabled = it)) },
        )
        WelcomeDivider()
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowIcon(Icons.Rounded.GraphicEq)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "Calidad de reproducción",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = CanopyColors.Text,
                    )
                    Text(
                        quality.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalAccent.current,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CanopyColors.Canvas, CircleShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                audioQualityOptions(atmosAvailable).forEach { option ->
                    val choosable = option != AudioQuality.MAX || linked
                    val isSelected = option == quality
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .background(
                                if (isSelected) LocalAccent.current else Color.Transparent,
                                CircleShape,
                            )
                            .clickable(enabled = choosable) { onUpdateSettings(settings.copy(audioQuality = option)) }
                            .alpha(if (choosable) 1f else 0.4f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.Black else CanopyColors.Muted,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            WelcomeDivider()
            Spacer(Modifier.height(12.dp))

            val steps = OrchardSettings.CACHE_SIZE_STEPS_MB
            val index = steps.indexOfFirst { it >= settings.cacheSizeMb }.takeIf { it >= 0 } ?: steps.lastIndex

            Row(verticalAlignment = Alignment.CenterVertically) {
                RowIcon(Icons.Rounded.Storage)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Tamaño de caché de audio",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = CanopyColors.Text,
                    )
                    Text(
                        "Guarda hasta ${formatCacheSize(steps[index])} de música reproducida",
                        style = MaterialTheme.typography.bodySmall,
                        color = CanopyColors.Muted,
                    )
                }
                Text(
                    formatCacheSize(steps[index]),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = LocalAccent.current,
                )
            }

            Slider(
                value = index.toFloat(),
                onValueChange = { onUpdateSettings(settings.copy(cacheSizeMb = steps[it.roundToInt()])) },
                valueRange = 0f..steps.lastIndex.toFloat(),
                steps = steps.size - 2,
                colors = SliderDefaults.colors(
                    thumbColor = LocalAccent.current,
                    activeTrackColor = LocalAccent.current,
                    inactiveTrackColor = CanopyColors.Canvas,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

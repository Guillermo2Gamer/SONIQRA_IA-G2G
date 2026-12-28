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

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.mobile.model.OrchardSettings
import dev.sfg.orchard.mobile.ui.components.tr
import dev.sfg.orchard.mobile.settings.CacheManager

@Composable
internal fun PlaybackPage(
    settings: OrchardSettings,
    onSettings: (OrchardSettings) -> Unit,
    onAutoplayEnabled: ((Boolean) -> Unit)?,
) {
    val atmosAvailable = appleAtmosQualityAvailable(settings)
    SectionLabel("Calidad")
    SettingsPanel(index = 1) {
        QualityRow(settings.audioQuality, { onSettings(settings.copy(audioQuality = it)) }, atmosAvailable = atmosAvailable)
        PanelDivider()
        QualityRow(
            settings.cellularAudioQuality,
            { onSettings(settings.copy(cellularAudioQuality = it)) },
            atmosAvailable = atmosAvailable,
            title = "Mobile data quality",
            icon = Icons.Rounded.SignalCellularAlt,
        )
        PanelDivider()
        ToggleRow(
            title = "Show audio bitrate",
            subtitle = "Display streaming bitrate under the scrubber",
            icon = Icons.Rounded.Speed,
            checked = settings.showBitrate,
            onChecked = { onSettings(settings.copy(showBitrate = it)) },
        )
    }

    SectionLabel("Sound", 2)
    SettingsPanel(index = 3) {
        EqualizerRow(settings, onSettings)
        PanelDivider()
        ToggleRow(
            title = "Volumen exponencial",
            subtitle = "Control más fino a volumen bajo",
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            checked = settings.exponentialVolumeEnabled,
            onChecked = { onSettings(settings.copy(exponentialVolumeEnabled = it)) },
        )
        PanelDivider()
        ToggleRow(
            title = "Normalización de volumen",
            subtitle = "Iguala el volumen entre canciones",
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            checked = settings.volumeNormalizationEnabled,
            onChecked = { onSettings(settings.copy(volumeNormalizationEnabled = it)) },
        )
    }

    SectionLabel("Cola", 4)
    SettingsPanel(index = 5) {
        ToggleRow(
            title = "Reproducción automática",
            subtitle = "Sigue con música parecida al terminar la cola",
            icon = Icons.Rounded.Loop,
            checked = settings.autoplayEnabled,
            onChecked = { enabled ->
                onAutoplayEnabled?.invoke(enabled) ?: onSettings(settings.copy(autoplayEnabled = enabled))
            },
        )
    }

    SectionLabel("Dispositivos", 6)
    SettingsPanel(index = 7) { ChromecastSettingsRow() }

    SectionLabel("YouTube Music", 8)
    SettingsPanel(index = 9) { YouTubeLanguageRow(settings.youtubeLanguage) { onSettings(settings.copy(youtubeLanguage = it)) } }

    SectionLabel("Historial", 8)
    SettingsPanel(index = 9) {
        ToggleRow(
            title = "Guardar en historial de YouTube Music",
            subtitle = "Las canciones que escuches se guardan en tu historial de YouTube Music",
            icon = Icons.Rounded.History,
            checked = settings.sendYouTubeHistory,
            onChecked = { onSettings(settings.copy(sendYouTubeHistory = it)) },
        )
        ToggleRow(
            title = "Guardar en historial de Apple Music",
            subtitle = "Lo que escuches aparece en Recientes en tus otros dispositivos Apple Music",
            icon = Icons.Rounded.History,
            checked = settings.sendAppleMusicHistory,
            onChecked = { onSettings(settings.copy(sendAppleMusicHistory = it)) },
        )
    }
}

@Composable
internal fun AppearancePage(
    settings: OrchardSettings,
    onSettings: (OrchardSettings) -> Unit,
    onHomeLayout: () -> Unit,
) {
    SectionLabel("Cambiar tema")
    SettingsPanel(index = 1) { ColourSourceRow(settings, onSettings) }

    SectionLabel(tr("Tamaño de la app", "App size"), 2)
    SettingsPanel(index = 3) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            RowTitle(tr("Zoom de toda la app", "Whole-app zoom"))
            RowSubtitle(tr("Más pequeño o más grande: ${(settings.appZoom * 100).toInt()}%", "Smaller or bigger: ${(settings.appZoom * 100).toInt()}%"))
            androidx.compose.material3.Slider(
                value = settings.appZoom,
                onValueChange = { onSettings(settings.copy(appZoom = it)) },
                valueRange = 0.8f..1.3f,
                steps = 9,
                colors = settingsSliderColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth()) {
                Text("80%", color = SettingsStyle.Caption, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Text("130%", color = SettingsStyle.Caption, style = MaterialTheme.typography.labelMedium)
            }
        }
    }

    SectionLabel("Inicio", 4)
    SettingsPanel(index = 5) {
        ActionRow(
            title = "Diseño del Inicio",
            subtitle = "Reordena y oculta secciones del Inicio",
            icon = Icons.Rounded.GridView,
            onClick = onHomeLayout,
        )
    }

    SectionLabel("Navegación", 6)
    SettingsPanel(index = 5) {
        ToggleRow(
            title = "Pestaña de Ajustes",
            subtitle = "Muestra Ajustes en la barra inferior",
            icon = Icons.Rounded.Settings,
            checked = settings.showSettingsTab,
            onChecked = { onSettings(settings.copy(showSettingsTab = it)) },
        )
    }

    SectionLabel("Reproductor", 8)
    SettingsPanel(index = 7) {
        ToggleRow(
            title = "Gestos del reproductor",
            subtitle = "Desliza para saltar y toca la portada para Me gusta",
            icon = Icons.Rounded.TouchApp,
            checked = settings.playerGesturesEnabled,
            onChecked = { onSettings(settings.copy(playerGesturesEnabled = it)) },
        )
    }

    SectionLabel("Fondo", 10)
    SettingsPanel(index = 9) {
        ToggleRow(
            title = "Fondo animado",
            subtitle = "Colores de la portada detrás de la app",
            icon = Icons.Rounded.AutoAwesome,
            checked = settings.animatedBackground,
            onChecked = { onSettings(settings.copy(animatedBackground = it)) },
        )
        BackdropControls(settings, onSettings)
    }
}

/** SONIQRA theme picker: preset colours plus a full custom palette, persisted in settings. */
@Composable
private fun ColourSourceRow(settings: OrchardSettings, onSettings: (OrchardSettings) -> Unit) {
    val selected = settings.themeAccentArgb
    val initialHsv = remember(selected) {
        if (selected != 0) {
            FloatArray(3).also { android.graphics.Color.colorToHSV(selected, it) }
        } else floatArrayOf(140f, 0.85f, 1f)
    }
    var hue by remember(selected) { androidx.compose.runtime.mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(selected) { androidx.compose.runtime.mutableFloatStateOf(initialHsv[1].coerceIn(0.15f, 1f)) }
    var brightness by remember(selected) { androidx.compose.runtime.mutableFloatStateOf(initialHsv[2].coerceIn(0.35f, 1f)) }
    var paletteOpen by remember { androidx.compose.runtime.mutableStateOf(false) }
    val presets = dev.sfg.orchard.mobile.ui.theme.SoniqraThemePresets.dropLast(1)
    val isCustom = selected != 0 && presets.none { it.second.toArgb() == selected }
    fun applyCustom(h: Float = hue, sat: Float = saturation, bri: Float = brightness) {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, sat, bri))
        onSettings(settings.copy(themeAccentArgb = argb, useSystemColors = false))
    }
    Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RowIcon(Icons.Rounded.Palette)
            Column {
                RowTitle("Cambiar tema")
                RowSubtitle("Elige el color de SONIQRA; el vidrio translúcido se tiñe con él")
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        ) {
            presets.forEach { (name, color) ->
                val argb = color.toArgb()
                val isSelected = selected == argb
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .size(38.dp)
                        .background(color, androidx.compose.foundation.shape.CircleShape)
                        .border(
                            if (isSelected) 3.dp else 1.dp,
                            if (isSelected) Color.White else Color.White.copy(alpha = 0.35f),
                            androidx.compose.foundation.shape.CircleShape,
                        )
                        .clickable { onSettings(settings.copy(themeAccentArgb = argb, useSystemColors = false)) },
                )
            }
            // Last circle is the palette: any colour Guille wants, never a cut-off preset.
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(38.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.sweepGradient(
                            listOf(
                                Color(0xFFFF2D78), Color(0xFFFF8A3D), Color(0xFFFFC94D),
                                Color(0xFF1ED760), Color(0xFF00E5FF), Color(0xFF8B46FF),
                                Color(0xFFFF2D78),
                            ),
                        ),
                        androidx.compose.foundation.shape.CircleShape,
                    )
                    .border(
                        if (isCustom || paletteOpen) 3.dp else 1.dp,
                        if (isCustom || paletteOpen) Color.White else Color.White.copy(alpha = 0.35f),
                        androidx.compose.foundation.shape.CircleShape,
                    )
                    .clickable { paletteOpen = !paletteOpen },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    Icons.Rounded.Palette,
                    contentDescription = "Paleta de colores personalizada",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (paletteOpen) {
            val customColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(top = 18.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(38.dp)
                        .background(customColor, androidx.compose.foundation.shape.CircleShape)
                        .border(2.dp, Color.White, androidx.compose.foundation.shape.CircleShape),
                )
                Column {
                    Text(
                        "Tu color",
                        color = SettingsStyle.Title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "#%06X".format(customColor.toArgb() and 0xFFFFFF),
                        color = SettingsStyle.Title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text("Color", color = SettingsStyle.Title, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
            androidx.compose.material3.Slider(
                value = hue,
                onValueChange = { hue = it; applyCustom(h = it) },
                valueRange = 0f..360f,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = customColor,
                    activeTrackColor = customColor,
                    inactiveTrackColor = Color.White.copy(alpha = 0.20f),
                ),
            )
            Text("Intensidad", color = SettingsStyle.Title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            androidx.compose.material3.Slider(
                value = saturation,
                onValueChange = { saturation = it; applyCustom(sat = it) },
                valueRange = 0.15f..1f,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = customColor,
                    activeTrackColor = customColor,
                    inactiveTrackColor = Color.White.copy(alpha = 0.20f),
                ),
            )
            Text("Brillo", color = SettingsStyle.Title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            androidx.compose.material3.Slider(
                value = brightness,
                onValueChange = { brightness = it; applyCustom(bri = it) },
                valueRange = 0.35f..1f,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = customColor,
                    activeTrackColor = customColor,
                    inactiveTrackColor = Color.White.copy(alpha = 0.20f),
                ),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
            SettingsSegmented(
                options = listOf(false to "Tema SONIQRA", true to "Colores del sistema"),
                selected = settings.useSystemColors,
                onSelect = { onSettings(settings.copy(useSystemColors = it, themeAccentArgb = if (it) 0 else if (settings.themeAccentArgb != 0) settings.themeAccentArgb else android.graphics.Color.rgb(255, 45, 120))) },
            )
        }
    }
}

private val orchardSwatches = listOf(
    Color(0xFF44604F), Color(0xFF5F9A76), Color(0xFF8CC4A0), Color(0xFFA0D6B4), Color(0xFFC4E0CB),
)

@Composable
internal fun StoragePage(
    settings: OrchardSettings,
    cacheSizeBytes: Long,
    isClearingCache: Boolean,
    onSettings: (OrchardSettings) -> Unit,
    onClearCache: () -> Unit,
    downloadedBytes: Long,
    onDeleteAllDownloads: () -> Unit,
) {
    SectionLabel("Cache")
    SettingsPanel(index = 1) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text(
                CacheManager.formatStorageSize(cacheSizeBytes),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = SettingsStyle.Title,
            )
            RowSubtitle("Temporary audio, artwork and network cache")
        }
        PanelDivider()
        CacheSizeRow(settings, onSettings)
        PanelDivider()
        ArtworkCacheSizeRow(settings, onSettings)
        PanelDivider()
        ClearCacheRow(cacheSizeBytes = cacheSizeBytes, isClearing = isClearingCache, onClear = onClearCache)
    }

    SectionLabel("Descargas", 2)
    SettingsPanel(index = 3) {
        SdCardDownloadsRow(settings, onSettings)
        PanelDivider()
        DeleteDownloadsRow(downloadedBytes = downloadedBytes, onDelete = onDeleteAllDownloads)
    }
}

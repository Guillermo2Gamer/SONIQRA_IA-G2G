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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.connect.BuildConfig
import dev.sfg.orchard.mobile.DISCORD_INVITE_URL
import dev.sfg.orchard.mobile.MobileUpdateMetadata
import dev.sfg.orchard.mobile.UpdateState
import dev.sfg.orchard.mobile.model.OrchardSettings
import dev.sfg.orchard.mobile.ui.components.tr

@Composable
internal fun MixingPage(settings: OrchardSettings, onSettings: (OrchardSettings) -> Unit) {
    SectionLabel(tr("Transiciones", "Transitions"))
    SettingsPanel(index = 1) { CrossfadeRow(settings, onSettings) }

    SectionLabel(tr("Sin música", "Non-music"), 2)
    SettingsPanel(index = 3) {
        NonMusicSkipRow(settings.nonMusicSkip) { onSettings(settings.copy(nonMusicSkip = it)) }
    }

    SectionLabel(tr("Música hecha con IA", "AI-generated music"), 4)
    SettingsPanel(index = 5) { SlopSettingsRow(settings, onSettings) }
}

@Composable
internal fun ArtworkPage(settings: OrchardSettings, onSettings: (OrchardSettings) -> Unit) {
    SectionLabel("Motion")
    SettingsPanel(index = 1) {
        ToggleRow(
            title = "Animated artwork",
            subtitle = "Move artwork while music plays",
            icon = Icons.Rounded.Image,
            checked = settings.animatedArtwork,
            onChecked = { onSettings(settings.copy(animatedArtwork = it)) },
        )
        PanelDivider()
        ToggleRow(
            title = "Download animated artwork",
            subtitle = "Save motion covers for offline playback, within the artwork cache limit",
            icon = Icons.Rounded.Download,
            checked = settings.downloadAnimatedArtwork,
            onChecked = { onSettings(settings.copy(downloadAnimatedArtwork = it)) },
        )
    }

    SectionLabel("Calidad", 2)
    SettingsPanel(index = 3) { ArtworkQualityRows(settings, onSettings) }

    SectionLabel("Fuentes", 4)
    SettingsPanel(index = 5) { ArtworkSourceOrder(settings, onSettings) }
}

@Composable
internal fun LyricsPage(settings: OrchardSettings, onSettings: (OrchardSettings) -> Unit) {
    LyricsMotionSection(settings, onSettings, labelIndex = 0)
    LyricsProvidersSection(settings, onSettings, labelIndex = 2)
    LyricTranslationSection(settings, onSettings, labelIndex = 4)
}

@Composable
internal fun AboutPage(
    settings: OrchardSettings,
    updateState: UpdateState,
    onSettings: (OrchardSettings) -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: (MobileUpdateMetadata) -> Unit,
    onShowNotes: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(start = 6.dp, top = 20.dp)) {
        Text(
            "SONIQRA IA ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
            color = SettingsStyle.Title,
        )
        if (BuildConfig.CODENAME.isNotBlank()) RowSubtitle("\"${BuildConfig.CODENAME}\"")
    }

    SectionLabel("Actualizaciones", 1)
    SettingsPanel(index = 2) {
        val available = (updateState as? UpdateState.Available)?.metadata
        if (available != null) {
            ActionRow(
                title = "Actualización disponible (${available.version})",
                subtitle = if (available.codename.isNotBlank()) "\"${available.codename}\" • Tap to install" else "Toca para instalar",
                icon = Icons.Rounded.SystemUpdate,
                onClick = { onInstallUpdate(available) },
            )
            PanelDivider()
            ActionRow(
                title = "Novedades",
                subtitle = "Ver cambios en SONIQRA IA ${available.version}",
                icon = Icons.Rounded.Description,
                onClick = onShowNotes,
            )
        } else {
            ActionRow(
                title = "Novedades",
                subtitle = updateSubtitle(settings),
                icon = Icons.Rounded.Description,
                onClick = onShowNotes,
            )
            if (BuildConfig.UPDATER_ENABLED) {
                PanelDivider()
                ActionRow(
                    title = "Buscar actualizaciones",
                    subtitle = "Buscar actualizaciones de SONIQRA IA",
                    icon = Icons.Rounded.SystemUpdate,
                    onClick = onCheckForUpdates,
                )
            }
        }
        if (BuildConfig.UPDATER_ENABLED) {
            PanelDivider()
            ToggleRow(
                title = "Canal beta",
                subtitle = "Versiones beta desde GitHub; pueden ser menos estables.",
                icon = Icons.Rounded.Science,
                checked = settings.betaChannelEnabled,
                onChecked = { onSettings(settings.copy(betaChannelEnabled = it)) },
            )
        }
    }

    val uriHandler = LocalUriHandler.current
    SectionLabel("Crédito", 3)
    SettingsPanel(index = 4) {
        ActionRow(
            title = "Basado en Orchard",
            subtitle = "SONIQRA IA es un fork de Orchard (SFG545), licencia AGPL-3.0",
            icon = Icons.Rounded.Info,
            onClick = {},
        )
    }
    SectionLabel("Comunidad", 5)
    SettingsPanel(index = 6) {
        ActionRow(
            title = "Comunidad SONIQRA IA",
            subtitle = "Ayuda y novedades",
            icon = Icons.Rounded.Groups,
            // openUri throws when no app handles the link.
            onClick = { runCatching { uriHandler.openUri(DISCORD_INVITE_URL) } },
        )
    }
}

private fun updateSubtitle(settings: OrchardSettings): String = when {
    !BuildConfig.UPDATER_ENABLED -> "Actualizaciones desactivadas"
    settings.betaChannelEnabled -> "Canal beta • Al día"
    else -> "Al día"
}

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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sfg.orchard.mobile.model.OrchardSettings
import dev.sfg.orchard.mobile.ui.components.tr
import dev.sfg.orchard.mobile.playback.slop.SlopAction

@Composable
internal fun SlopSettingsRow(settings: OrchardSettings, onSettings: (OrchardSettings) -> Unit) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RowIcon(Icons.Rounded.AutoAwesome)
            Column {
                RowTitle(tr("Música hecha con IA", "AI-generated music"))
                RowSubtitle(tr("Usa la etiqueta \"Hecho con IA\" que YouTube muestra en la canción actual y las tres siguientes.", "Uses the \"Made with AI\" label YouTube shows on the playing song and the next three."))
            }
        }
        Spacer(Modifier.height(14.dp))
        SettingsSegmented(
            options = listOf(SlopAction.OFF to tr("No", "Off"), SlopAction.MARK to tr("Marcar", "Mark"),
                SlopAction.SKIP to tr("Saltar", "Skip"), SlopAction.REMOVE to tr("Quitar", "Remove")),
            selected = settings.slopAction,
            onSelect = { onSettings(settings.copy(slopAction = it)) },
        )
        Spacer(Modifier.height(8.dp))
        RowSubtitle(when (settings.slopAction) {
            SlopAction.OFF -> tr("No revisar canciones.", "Do not check songs.")
            SlopAction.MARK -> tr("Muestra una insignia IA en canciones marcadas.", "Show an AI badge on flagged songs.")
            SlopAction.SKIP -> tr("Marca y salta canciones marcadas.", "Mark and skip flagged songs.")
            SlopAction.REMOVE -> tr("Marca y quita canciones marcadas de la cola.", "Mark and remove flagged songs from the queue.")
        })
    }
    PanelDivider()
    ToggleRow(
        title = tr("Análisis de audio con IA (en desuso)", "Audio AI analysis (deprecated)"),
        subtitle = tr("También descarga canciones y analiza el audio buscando huellas de IA. Este detector no caza la música IA nueva.", "Also download songs and analyse the audio for AI-generation artifacts. This detector misses newer AI music."),
        icon = Icons.Rounded.GraphicEq,
        checked = settings.slopAudioScan,
        enabled = settings.slopAction != SlopAction.OFF,
        onChecked = { onSettings(settings.copy(slopAudioScan = it)) },
    )
}

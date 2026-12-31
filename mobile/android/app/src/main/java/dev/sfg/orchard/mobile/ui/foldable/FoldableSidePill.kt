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


package dev.sfg.orchard.mobile.ui.foldable

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.mobile.ui.components.ArtworkTile
import dev.sfg.orchard.mobile.ui.components.dockGlass
import dev.sfg.orchard.mobile.ui.components.soniqraFocus
import dev.sfg.orchard.mobile.ui.components.tr
import dev.sfg.orchard.mobile.ui.navigation.Routes

private data class SidebarItem(val route: String?, val label: String, val icon: ImageVector)

/**
 * Spotify-style left sidebar for horizontal / wide layouts, in FENORA translucent glass:
 * Inicio, Buscar, Tu biblioteca, Crear and DJ IA, with the mini player at its foot.
 * Vertical phones never see it; they keep the bottom dock.
 */
@Composable
fun SoniqraSidebar(
    currentRoute: String?,
    onSelect: (String) -> Unit,
    onSearch: () -> Unit,
    showSettings: Boolean,
    modifier: Modifier = Modifier,
    miniPlayer: @Composable () -> Unit,
) {
    val filter = dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilterState.current
    val accent = dev.sfg.orchard.mobile.ui.theme.LocalAccent.current
    Column(
        modifier = modifier
            .width(248.dp)
            .fillMaxHeight()
            // Accent-tinted glass painted before the cutout inset padding, so
            // the panel itself runs edge to edge under the notch with no black
            // strip; only the rows step aside for the camera.
            .background(
                Brush.horizontalGradient(
                    listOf(
                        lerp(Color(0xFF16101F), accent, 0.38f).copy(alpha = 0.97f),
                        lerp(Color(0xFF12101A), accent, 0.20f).copy(alpha = 0.90f),
                    ),
                ),
                RectangleShape,
            )
            .drawBehind {
                drawLine(
                    color = accent.copy(alpha = 0.55f),
                    start = Offset(size.width - 1f, 0f),
                    end = Offset(size.width - 1f, size.height),
                    strokeWidth = 2f,
                )
            }
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Start))
            .padding(start = 14.dp, end = 10.dp, top = 52.dp, bottom = 8.dp)
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        ) {
            // Real logo beside the S, same height as the letters.
            dev.sfg.orchard.mobile.ui.components.OrchardMark(Modifier.size(21.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "SONIQRA IA",
                color = Color.White,
                fontSize = 21.sp,
                maxLines = 1,
                softWrap = false,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        // YouTube mode: the sidebar BECOMES YouTube navigation
        // (Principal / Suscripciones / Shorts / Crear / Mi perfil), like
        // YouTube. The music rows return with the Música button; the mini
        // player stays at the foot either way.
        if (filter == dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter.VIDEOS) {
            val tab = dev.sfg.orchard.mobile.ui.screens.SoniqraYouTubeTabState.current
            fun selectYouTubeTab(index: Int) {
                dev.sfg.orchard.mobile.ui.screens.SoniqraYouTubeTabState.current = index
                onSelect(Routes.HOME)
            }
            SidebarRow(Icons.Rounded.Home, tr("Principal", "Home"), currentRoute == Routes.HOME && tab == 0) {
                selectYouTubeTab(0)
            }
            SidebarRow(Icons.Rounded.Subscriptions, tr("Suscripciones", "Subscriptions"), currentRoute == Routes.HOME && tab == 1) {
                selectYouTubeTab(1)
            }
            SidebarRow(Icons.Rounded.SmartDisplay, "Shorts", currentRoute == Routes.HOME && tab == 2) {
                selectYouTubeTab(2)
            }
            SidebarRow(Icons.Rounded.AddCircleOutline, tr("Crear", "Create"), currentRoute == Routes.HOME && tab == 3) {
                selectYouTubeTab(3)
            }
            SidebarRow(
                Icons.Rounded.AccountCircle, tr("Mi perfil", "My profile"),
                currentRoute == Routes.HOME && tab == 4,
                avatarUrl = dev.sfg.orchard.mobile.ui.screens.SoniqraVideoState.account.value?.avatarUrl.orEmpty(),
            ) {
                selectYouTubeTab(4)
            }
        } else {
        SidebarRow(Icons.Rounded.Home, tr("Inicio", "Home"), currentRoute == Routes.HOME && filter != dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter.DJ_IA) {
            dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilterState.current =
                dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter.TODO
            onSelect(Routes.HOME)
        }
        SidebarRow(Icons.Rounded.Search, tr("Buscar", "Search"), currentRoute == Routes.SEARCH, onClick = onSearch)
        SidebarRow(Icons.Rounded.LibraryMusic, tr("Tu biblioteca", "Your library"), currentRoute == Routes.LIBRARY) {
            onSelect(Routes.LIBRARY)
        }
        SidebarRow(Icons.Rounded.Add, tr("Crear", "Create"), currentRoute == Routes.CREATE) {
            onSelect(Routes.CREATE)
        }
        SidebarRow(
            Icons.Rounded.AutoAwesome,
            "DJ IA",
            currentRoute == Routes.HOME && filter == dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter.DJ_IA,
        ) {
            dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilterState.current =
                dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter.DJ_IA
            onSelect(Routes.HOME)
        }
        if (showSettings) {
            SidebarRow(Icons.Rounded.Person, tr("Ajustes", "Settings"), currentRoute == Routes.SETTINGS) {
                onSelect(Routes.SETTINGS)
            }
        }
        }
        Spacer(Modifier.weight(1f))
        // Shorts immersive: the mini player steps aside, sidebar nav stays.
        if (!dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive()) {
            miniPlayer()
        }
    }
}

@Composable
private fun SidebarRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    avatarUrl: String = "",
    onClick: () -> Unit,
) {
    val background by animateColorAsState(
        if (selected) Color.White.copy(alpha = 0.18f) else Color.Transparent,
        tween(180),
        label = "SidebarSelect",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .soniqraFocus(RoundedCornerShape(14.dp))
            .clickable(role = Role.Tab, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (avatarUrl.isNotBlank()) {
            // Account photo, like YouTube's native profile button.
            ArtworkTile(avatarUrl, label, Modifier.size(26.dp).clip(CircleShape), 999)
        } else {
            Icon(
                icon,
                contentDescription = label,
                tint = if (selected) Color.White else Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.85f),
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

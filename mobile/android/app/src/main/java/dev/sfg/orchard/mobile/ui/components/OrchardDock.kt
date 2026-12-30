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

package dev.sfg.orchard.mobile.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.sfg.orchard.mobile.ui.glass.GlassTone
import dev.sfg.orchard.mobile.ui.glass.LocalGlass
import dev.sfg.orchard.mobile.ui.glass.glassPane
import dev.sfg.orchard.mobile.ui.navigation.Routes
import dev.sfg.orchard.mobile.ui.theme.LocalAccent
import kotlin.math.roundToInt
import kotlin.math.sign

data class BottomDestination(val route: String, val label: String, val icon: ImageVector)

private val destinations = listOf(
    BottomDestination(Routes.HOME, "Inicio", Icons.Rounded.Home),
    BottomDestination(Routes.LIBRARY, "Biblioteca", Icons.Rounded.LibraryMusic),
)

private val settingsDestination = BottomDestination(Routes.SETTINGS, "Ajustes", Icons.Rounded.Person)

/**
 * Height the resting dock occupies. Screens reserve this much bottom content padding so their
 * last row can still be scrolled clear of the floating chrome.
 */
val OrchardChromeHeight = 182.dp

private val NavHeight = 64.dp
private val CollapsedSize = 56.dp
private val DockGap = 8.dp

/**
 * Floating split dock: a tab pill with a round search button beside it, the mini player above.
 * While [collapsed], the pill shrinks to the current tab and the player slides in between.
 */
@Composable
fun OrchardDock(
    currentRoute: String?,
    onSelect: (String) -> Unit,
    onSearch: () -> Unit,
    collapsed: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    showSettings: Boolean = false,
    player: @Composable () -> Unit,
) {
    // Spotify-style vertical chrome: mini player, then a full-width translucent
    // bottom bar (Inicio / Buscar / Tu biblioteca / Crear) over the content.
    Column(modifier.fillMaxWidth()) {
        // Shorts is immersive: no mini player over the video, only the
        // clean navigation bar stays.
        val shortsImmersive = dev.sfg.orchard.mobile.ui.screens.soniqraShortsImmersive()
        if (!shortsImmersive) {
            // Controller labels are part of the dock layout (only visible with a
            // gamepad connected), so they never float over the artists/content.
            Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                GamepadHintBar()
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { player() }
        }
        val accent = LocalAccent.current
        Row(
            Modifier.fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.96f)),
                    ),
                )
                .navigationBarsPadding()
                .height(62.dp)
                .padding(horizontal = 8.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // YouTube mode: the bottom bar BECOMES YouTube navigation
            // (Principal / Suscripciones / Shorts / Crear / Mi perfil),
            // like YouTube. Music tabs return with the Música button.
            val youtubeMode = dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilterState.current ==
                dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter.VIDEOS
            val youtubeTab = dev.sfg.orchard.mobile.ui.screens.SoniqraYouTubeTabState.current
            fun selectYouTubeTab(index: Int): () -> Unit = {
                dev.sfg.orchard.mobile.ui.screens.SoniqraYouTubeTabState.current = index
                onSelect(Routes.HOME)
            }
            val tabs = if (youtubeMode) {
                listOf(
                    Triple(tr("Principal", "Home"), Icons.Rounded.Home, currentRoute == Routes.HOME && youtubeTab == 0) to selectYouTubeTab(0),
                    Triple(tr("Suscripciones", "Subscriptions"), Icons.Rounded.Subscriptions, currentRoute == Routes.HOME && youtubeTab == 1) to selectYouTubeTab(1),
                    Triple("Shorts", Icons.Rounded.SmartDisplay, currentRoute == Routes.HOME && youtubeTab == 2) to selectYouTubeTab(2),
                    Triple(tr("Crear", "Create"), Icons.Rounded.AddCircleOutline, currentRoute == Routes.HOME && youtubeTab == 3) to selectYouTubeTab(3),
                    Triple(tr("Mi perfil", "My profile"), Icons.Rounded.AccountCircle, currentRoute == Routes.HOME && youtubeTab == 4) to selectYouTubeTab(4),
                )
            } else {
                listOf(
                    Triple(tr("Inicio", "Home"), Icons.Rounded.Home, currentRoute == Routes.HOME) to { onSelect(Routes.HOME) },
                    Triple(tr("Buscar", "Search"), Icons.Rounded.Search, currentRoute == Routes.SEARCH) to onSearch,
                    Triple(tr("Tu biblioteca", "Your library"), Icons.Rounded.LibraryMusic, currentRoute == Routes.LIBRARY) to { onSelect(Routes.LIBRARY) },
                    Triple(tr("Crear", "Create"), Icons.Rounded.Add, currentRoute == Routes.CREATE) to { onSelect(Routes.CREATE) },
                )
            }
            tabs.forEach { (tab, action) ->
                val (label, icon, selected) = tab
                val tint by animateColorAsState(
                    targetValue = if (selected) accent else Color.White.copy(alpha = 0.72f),
                    animationSpec = tween(320),
                    label = "DockTint",
                )
                Column(
                    Modifier.weight(1f).soniqraFocus(RoundedCornerShape(14.dp)).clickable(onClick = action).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, contentDescription = label, tint = tint)
                    Text(label, color = tint,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = if (youtubeMode) 10.sp else MaterialTheme.typography.labelSmall.fontSize,
                        ), maxLines = 1)
                }
            }
            if (showSettings && !youtubeMode) {
                Column(
                    Modifier.weight(1f).soniqraFocus(RoundedCornerShape(14.dp)).clickable { onSelect(Routes.SETTINGS) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = tr("Ajustes", "Settings"),
                        tint = if (currentRoute == Routes.SETTINGS) Color.White else Color.White.copy(alpha = 0.72f))
                    Text(tr("Ajustes", "Settings"), color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DockTabs(
    destinations: List<BottomDestination>,
    selected: BottomDestination?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val colors = ShortNavigationBarItemDefaults.colors(
        selectedIconColor = Color.White,
        selectedTextColor = Color.White,
        selectedIndicatorColor = accent.copy(alpha = 0.42f),
        unselectedIconColor = Color.White.copy(alpha = 0.72f),
        unselectedTextColor = Color.White.copy(alpha = 0.72f),
    )
    Row(
        modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        destinations.forEach { destination ->
            ShortNavigationBarItem(
                selected = destination == selected,
                onClick = { onSelect(destination.route) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = {
                    Text(
                        destination.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                },
                colors = colors,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Collapses the dock on downward content scroll and expands it on upward scroll. */
@Stable
class DockCollapseState(private val thresholdPx: Float) {
    var collapsed by mutableStateOf(false)
    private var travel = 0f

    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // Pulling past the top consumes nothing, so count it as upward travel.
            val dy = consumed.y + available.y.coerceAtLeast(0f)
            if (dy == 0f) return Offset.Zero
            if (dy.sign != travel.sign) travel = 0f
            travel += dy
            if (travel < -thresholdPx) collapsed = true else if (travel > thresholdPx) collapsed = false
            return Offset.Zero
        }
    }
}

@Composable
fun rememberDockCollapse(): DockCollapseState {
    val threshold = with(LocalDensity.current) { 24.dp.toPx() }
    return remember(threshold) { DockCollapseState(threshold) }
}

/** Shared pill treatment so the tabs, search and player read as one set. */
@Composable
internal fun Modifier.dockGlass(): Modifier {
    val glassTint = LocalGlass.current.tint
    val tint = if (glassTint != Color.Unspecified && glassTint.alpha > 0f) glassTint else LocalAccent.current
    return this
        .glassPane(CircleShape, GlassTone.CHROME)
        .clip(CircleShape)
        .background(tint.copy(alpha = 0.18f))
        .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
}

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

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import dev.sfg.orchard.mobile.auth.AuthState
import dev.sfg.orchard.mobile.model.CatalogItem
import dev.sfg.orchard.mobile.ui.motion.bounceClickable
import dev.sfg.orchard.mobile.ui.motion.riseIn
import dev.sfg.orchard.mobile.ui.components.ArtworkTile
import dev.sfg.orchard.mobile.ui.theme.CanopyColors
import dev.sfg.orchard.mobile.ui.theme.LocalAccent
import dev.sfg.orchard.mobile.ui.components.tr
import dev.sfg.orchard.mobile.ui.components.soniqraFocus

/** Masthead: mark and greeting as an eyebrow over the large title, avatar on the right. */
@Composable
internal fun GlassHomeHeader(
    auth: AuthState,
    onProfile: () -> Unit,
) {
    val firstName = remember(auth) { firstNameOf(auth) }
    val avatarUrl = (auth as? AuthState.SignedIn)?.avatarUrl.orEmpty()
    val greeting = remember(firstName) { "${greetingFor(java.time.LocalTime.now().hour)}, $firstName" }

    Column {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 12.dp, top = 34.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.riseIn(distance = 12f),
            ) {
                // The mark twirls in when Home opens. It is a tree; it has earned a little spin.
                val spin = remember { Animatable(-120f) }
                LaunchedEffect(Unit) { spin.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 120f)) }
                Text(
                    text = "S",
                    style = TextStyle(
                        brush = Brush.linearGradient(listOf(Color(0xFFFF8A65), Color(0xFFFF2D78), Color(0xFF8B46FF))),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    modifier = Modifier.graphicsLayer { rotationZ = spin.value },
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = CanopyColors.MutedStrong,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (SoniqraHomeFilterState.current == SoniqraHomeFilter.VIDEOS) "YouTube" else tr("Escuchar ahora", "Listen now"),
                fontSize = 30.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.02).em,
                color = CanopyColors.Text,
                maxLines = 1,
                modifier = Modifier.riseIn(1, distance = 22f),
            )
        }
        // Videos / YouTube button beside the profile avatar (not a chip).
        val videosActive = SoniqraHomeFilterState.current == SoniqraHomeFilter.VIDEOS
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(LocalAccent.current)
                .border(1.dp, if (videosActive) Color.Transparent else Color.White.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                .soniqraFocus(RoundedCornerShape(999.dp))
                .clickable {
                    SoniqraHomeFilterState.current =
                        if (videosActive) SoniqraHomeFilter.TODO else SoniqraHomeFilter.VIDEOS
                },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Videos de YouTube",
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (videosActive) "Música" else "Videos",
                    color = Color.Black,
                    fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        HeaderAction(onClick = onProfile, description = "Perfil") {
            ProfileAvatar(avatarUrl, firstName, Modifier.size(36.dp))
        }
    }
    SoniqraHomeChips()
    }
}

/** Spotify-style filter chips in FENORA glass. */
@Composable
internal fun SoniqraHomeChips() {
    // In YouTube mode the music chips (Todo/Música/Podcasts/DJ IA) disappear:
    // navigation there is Principal/Suscripciones/Shorts/Crear/Mi perfil.
    if (SoniqraHomeFilterState.current == SoniqraHomeFilter.VIDEOS) return
    val selected = SoniqraHomeFilterState.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SoniqraHomeFilter.entries.filter { it != SoniqraHomeFilter.VIDEOS }.forEach { filter ->
            val label = filter.label
            val active = selected == filter
            val chipColor by animateColorAsState(
                targetValue = if (active) LocalAccent.current else Color.White.copy(alpha = 0.10f),
                animationSpec = tween(320),
                label = "ChipColor",
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(chipColor)
                    .border(1.dp, if (active) Color.Transparent else Color.White.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                    .soniqraFocus(RoundedCornerShape(999.dp))
                    .clickable { SoniqraHomeFilterState.current = filter }
                    .padding(horizontal = 13.dp, vertical = 8.dp),
            ) {
                Text(
                    label,
                    color = if (active) Color.Black else CanopyColors.Text,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

internal fun greetingFor(hour: Int): String =
    when (hour) {
        in 5..11 -> "Buenos días"
        in 12..17 -> "Buenas tardes"
        else -> "Buenas noches"
    }

/** 48dp touch target around a smaller glyph. */
@Composable
private fun HeaderAction(
    onClick: () -> Unit,
    description: String,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .bounceClickable(CircleShape, 0.85f, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
internal fun ProfileAvatar(url: String, name: String, modifier: Modifier = Modifier) {
    if (url.isNotBlank()) {
        ArtworkTile(url = url, description = name, modifier = modifier, radius = 999)
    } else {
        Box(
            modifier = modifier.clip(CircleShape).background(CanopyColors.Surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = name,
                tint = LocalAccent.current,
                modifier = Modifier.fillMaxSize(0.6f),
            )
        }
    }
}

private fun firstNameOf(auth: AuthState): String =
    (auth as? AuthState.SignedIn)?.displayName?.trim()?.split(" ")?.firstOrNull()?.ifBlank { null }
        ?: "Guille"

/** Rail header led by the account avatar, e.g. "Tus playlists / Khyren Joseph". */
@Composable
internal fun AccountSectionTitle(
    label: String,
    auth: AuthState,
    onClick: () -> Unit,
) {
    val name = remember(auth) {
        (auth as? AuthState.SignedIn)?.displayName?.trim()?.ifBlank { null } ?: "Tu biblioteca"
    }
    val avatarUrl = (auth as? AuthState.SignedIn)?.avatarUrl.orEmpty()
    HomeSectionTitle(
        title = name,
        label = label,
        thumbnail = { ProfileAvatar(avatarUrl, name, Modifier.size(44.dp)) },
        onClick = onClick,
        showDivider = false,
    )
}

/** Rail title; [subtitle] sits above it as an eyebrow. */
@Composable
internal fun HomeSectionHeader(
    title: String,
    subtitle: String? = null,
    onSeeAll: (() -> Unit)? = null,
) {
    HomeSectionTitle(title = title, label = subtitle?.ifBlank { null }, onClick = onSeeAll, showDivider = false)
}

/** Home filter chips; shared so the horizontal sidebar DJ IA entry lands on the same view. */
internal enum class SoniqraHomeFilter(val label: String) {
    TODO("Todo"), MUSICA("Música"), PODCASTS("Podcasts"), VIDEOS("Videos"), DJ_IA("DJ IA")
}

internal object SoniqraHomeFilterState {
    var current by androidx.compose.runtime.mutableStateOf(SoniqraHomeFilter.TODO)
}

/**
 * YouTube-mode section, shared so the navigation itself can drive it:
 * 0 Principal, 1 Suscripciones, 2 Shorts, 3 Crear, 4 Mi perfil/Historial.
 * In YouTube mode the sidebar (horizontal) and bottom bar (vertical) BECOME
 * this navigation, like YouTube; the music navigation returns with Música.
 */
internal object SoniqraYouTubeTabState {
    var current by androidx.compose.runtime.mutableStateOf(0)
}

/**
 * Shorts takes the whole useful area like YouTube: home header, search and
 * the mini player step aside, only the navigation stays.
 */
internal fun soniqraShortsImmersive(): Boolean =
    SoniqraHomeFilterState.current == SoniqraHomeFilter.VIDEOS &&
        SoniqraYouTubeTabState.current == 2

/** Podcast detection from the words YouTube Music itself puts on the item or its shelf. */
internal fun isPodcastItem(item: CatalogItem, sectionTitle: String = ""): Boolean {
    val text = (item.title + " " + catalogSubtitle(item) + " " + sectionTitle).lowercase()
    return "podcast" in text || "episodio" in text || "episode" in text
}

internal fun itemMatchesHomeFilter(
    item: CatalogItem,
    filter: SoniqraHomeFilter,
    sectionTitle: String = "",
): Boolean = when (filter) {
    SoniqraHomeFilter.TODO -> true
    SoniqraHomeFilter.MUSICA -> !isPodcastItem(item, sectionTitle)
    SoniqraHomeFilter.PODCASTS -> isPodcastItem(item, sectionTitle)
    SoniqraHomeFilter.VIDEOS -> false
    SoniqraHomeFilter.DJ_IA -> false
}

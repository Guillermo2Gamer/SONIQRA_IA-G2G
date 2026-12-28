package dev.sfg.orchard.mobile.ui.foldable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.mobile.auth.AuthState
import dev.sfg.orchard.mobile.ui.components.soniqraFocus
import dev.sfg.orchard.mobile.ui.screens.ProfileAvatar
import dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilter
import dev.sfg.orchard.mobile.ui.screens.SoniqraHomeFilterState
import dev.sfg.orchard.mobile.ui.theme.CanopyColors
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

/** Page title with the Videos button beside the account avatar, same as vertical. */
@Composable
internal fun FoldableHomeHeader(auth: AuthState, onProfile: () -> Unit) {
    val name = (auth as? AuthState.SignedIn)?.displayName.orEmpty()
    val avatarUrl = (auth as? AuthState.SignedIn)?.avatarUrl.orEmpty()
    val videosActive = SoniqraHomeFilterState.current == SoniqraHomeFilter.VIDEOS
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 26.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (videosActive) "YouTube" else "Escuchar ahora",
                style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
                color = CanopyColors.Text,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (videosActive) LocalAccent.current else Color.White.copy(alpha = 0.10f))
                        .border(
                            1.dp,
                            if (videosActive) Color.Transparent else Color.White.copy(alpha = 0.30f),
                            RoundedCornerShape(999.dp),
                        )
                        .soniqraFocus(RoundedCornerShape(999.dp))
                        .clickable {
                            SoniqraHomeFilterState.current =
                                if (videosActive) SoniqraHomeFilter.TODO else SoniqraHomeFilter.VIDEOS
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = "Videos de YouTube",
                            tint = if (videosActive) Color.Black else CanopyColors.Text,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (videosActive) "Música" else "Videos",
                            color = if (videosActive) Color.Black else CanopyColors.Text,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                ProfileAvatar(
                    url = avatarUrl,
                    name = name.ifBlank { "Cuenta" },
                    modifier = Modifier.size(42.dp).clip(CircleShape)
                        .soniqraFocus(CircleShape)
                        .clickable(onClick = onProfile),
                )
            }
        }
        dev.sfg.orchard.mobile.ui.screens.SoniqraHomeChips()
    }
}

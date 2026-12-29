package dev.sfg.orchard.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sfg.orchard.mobile.ui.components.tr
import dev.sfg.orchard.mobile.ui.theme.LocalAccent

@Composable
fun CreateScreen(
    onCreatePlaylist: (String) -> Unit,
    onDjIa: () -> Unit,
    onVideos: () -> Unit,
    onDownloads: () -> Unit = {},
) {
    var title by remember { mutableStateOf("") }
    var created by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(tr("Crear", "Create"), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(
            tr("Nueva playlist, mezcla DJ IA o videos de YouTube.", "New playlist, DJ IA mix or YouTube videos."),
            color = Color.White.copy(alpha = 0.75f),
        )
        OutlinedTextField(
            value = title,
            onValueChange = { title = it; created = false },
            label = { Text(tr("Nombre de la playlist", "Playlist name")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { if (title.isNotBlank()) { onCreatePlaylist(title.trim()); created = true } },
            enabled = title.isNotBlank(),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = LocalAccent.current, contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) { Text(tr("Crear playlist", "Create playlist"), fontWeight = FontWeight.Bold) }
        if (created) Text(tr("Playlist creada.", "Playlist created."), color = LocalAccent.current, fontWeight = FontWeight.Bold)
        CreateOption(tr("Mezcla DJ IA", "DJ IA mix"), tr("Una mezcla para ti según tu música.", "A mix for you from your music."), onDjIa)
        CreateOption(tr("Videos de YouTube", "YouTube videos"), tr("Ver videos con la interfaz SONIQRA.", "Watch videos in the SONIQRA interface."), onVideos)
        CreateOption(tr("Descargas", "Downloads"), tr("Progreso y canciones/videos descargados.", "Progress and downloaded songs/videos."), onDownloads)
    }
}

@Composable
private fun CreateOption(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF1C1C26))
            .clickable { onClick() }
            .padding(18.dp),
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, color = Color.White.copy(alpha = 0.72f))
    }
}

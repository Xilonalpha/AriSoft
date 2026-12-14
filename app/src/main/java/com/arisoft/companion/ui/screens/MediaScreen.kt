package com.arisoft.companion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.arisoft.companion.*
import com.arisoft.companion.engines.MediaGenerationEngine
import com.arisoft.companion.ui.theme.*
import java.io.File

@Composable
fun MediaScreen(state: AriSoftUiState, onIntent: (AriSoftIntent) -> Unit) {
    var selectedType by remember { mutableStateOf(MediaType.IMAGE) }
    var prompt by remember { mutableStateOf("") }
    var selectedStyle by remember { mutableStateOf(ImageStyle.REALISTIC) }
    var selectedGenre by remember { mutableStateOf(MusicGenre.CINEMATIC) }
    var durationSec by remember { mutableIntStateOf(15) }
    var selectedVoice by remember { mutableStateOf(MediaGenerationEngine.VOICE_RACHEL) }

    // Un singur LazyColumn unificat pentru tot ecranul Multimedia Studio
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── 1. Header ──────────────────────────────────────────────
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Palette, contentDescription = null, tint = AriSoftPurple, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("AriSoft Multimedia Studio", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Imagini Flux AI • Muzică MusicGen / Synth • Voce TTS • Video AI",
                        color = AriSoftTextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // ── 2. Media Type Selector ─────────────────────────────────
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MediaType.entries.forEach { type ->
                    val active = type == selectedType
                    val (icon, label) = when (type) {
                        MediaType.IMAGE -> "🖼️" to "Imagini"
                        MediaType.AUDIO_MUSIC -> "🎵" to "Muzică"
                        MediaType.AUDIO_SPEECH -> "🗣️" to "Voce"
                        MediaType.VIDEO -> "🎬" to "Video"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) AriSoftPurple.copy(alpha = 0.25f) else AriSoftSurface)
                            .border(1.dp, if (active) AriSoftPurple else AriSoftBorder, RoundedCornerShape(12.dp))
                            .clickable { selectedType = type }
                            .padding(vertical = 8.dp)
                            .testTag("media_type_${type.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "$icon $label",
                            color = if (active) AriSoftTextPrimary else AriSoftTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // ── 3. Options Specific to Selected Media Type ─────────────
        item {
            when (selectedType) {
                MediaType.IMAGE -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ImageStyle.entries) { style ->
                            val active = style == selectedStyle
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) AriSoftCyan.copy(alpha = 0.2f) else AriSoftSurface)
                                    .border(0.8.dp, if (active) AriSoftCyan else AriSoftBorder, RoundedCornerShape(12.dp))
                                    .clickable { selectedStyle = style }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(style.displayName, color = if (active) AriSoftCyan else AriSoftTextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
                MediaType.AUDIO_MUSIC -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(MusicGenre.entries) { genre ->
                            val active = genre == selectedGenre
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) AriSoftGreen.copy(alpha = 0.2f) else AriSoftSurface)
                                    .border(0.8.dp, if (active) AriSoftGreen else AriSoftBorder, RoundedCornerShape(12.dp))
                                    .clickable { selectedGenre = genre }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(genre.displayName, color = if (active) AriSoftGreen else AriSoftTextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
                MediaType.AUDIO_SPEECH -> {
                    val voices = listOf(
                        MediaGenerationEngine.VOICE_RACHEL to "Rachel (Feminin Cald)",
                        MediaGenerationEngine.VOICE_BELLA to "Bella (Feminin Expresiv)",
                        MediaGenerationEngine.VOICE_ADAM to "Adam (Masculin Profund)",
                        MediaGenerationEngine.VOICE_ANTONI to "Antoni (Masculin Clar)"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(voices) { (id, name) ->
                            val active = id == selectedVoice
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) AriSoftAmber.copy(alpha = 0.2f) else AriSoftSurface)
                                    .border(0.8.dp, if (active) AriSoftAmber else AriSoftBorder, RoundedCornerShape(12.dp))
                                    .clickable { selectedVoice = id }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(name, color = if (active) AriSoftAmber else AriSoftTextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
                MediaType.VIDEO -> {
                    Text(
                        "🎬 Generare Video AI (4 secunde, 24 FPS, Zeroscope v2 XL)",
                        color = AriSoftCyan,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // ── 4. Prompt Input + Generate Button ──────────────────────
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AriSoftSurface)
                    .border(1.dp, AriSoftBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("media_prompt_input"),
                    placeholder = {
                        Text(
                            when (selectedType) {
                                MediaType.IMAGE -> "Descrie imaginea (ex: 'Un oraș futurist pe Marte la apus')..."
                                MediaType.AUDIO_MUSIC -> "Descrie melodia (ex: 'Pian emoționant cu vioară și ploaie')..."
                                MediaType.AUDIO_SPEECH -> "Scrie textul pe care vrei să îl rostească AriSoft..."
                                MediaType.VIDEO -> "Descrie scena video (ex: 'Valurile oceanului sub aurora boreală')..."
                            },
                            color = AriSoftTextMuted,
                            fontSize = 12.sp
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AriSoftPurple,
                        unfocusedBorderColor = AriSoftBorder,
                        focusedContainerColor = AriSoftBlack,
                        unfocusedContainerColor = AriSoftBlack
                    )
                )

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = {
                        if (prompt.isNotBlank() && !state.isGeneratingMedia) {
                            when (selectedType) {
                                MediaType.IMAGE -> onIntent(AriSoftIntent.GenerateImage(prompt, selectedStyle))
                                MediaType.AUDIO_MUSIC -> onIntent(AriSoftIntent.GenerateMusic(prompt, selectedGenre, durationSec))
                                MediaType.AUDIO_SPEECH -> onIntent(AriSoftIntent.GenerateSpeech(prompt, selectedVoice))
                                MediaType.VIDEO -> onIntent(AriSoftIntent.GenerateVideo(prompt, 4))
                            }
                            prompt = ""
                        }
                    },
                    enabled = prompt.isNotBlank() && !state.isGeneratingMedia,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("generate_media_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = AriSoftPurple),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (state.isGeneratingMedia) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text(state.mediaProgressText.ifBlank { "Generare în curs..." }, fontSize = 12.sp)
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generează ${selectedType.label}", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // ── 5. Generated Media Gallery ─────────────────────────────
        if (state.generatedMedia.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Collections, contentDescription = null, tint = AriSoftTextMuted, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Galeria ta multimedia este goală", color = AriSoftTextSecondary, fontSize = 13.sp)
                        Text("Imaginile Flux AI sunt 100% gratuite și nu necesită cheie API!", color = AriSoftGreen, fontSize = 11.sp)
                    }
                }
            }
        } else {
            items(state.generatedMedia, key = { it.id }) { media ->
                MediaItemCard(
                    media = media,
                    isPlaying = state.currentlyPlayingMediaId == media.id,
                    onPlay = { onIntent(AriSoftIntent.PlayGeneratedAudio(media)) },
                    onStop = { onIntent(AriSoftIntent.StopAudioPlayback) },
                    onDelete = { onIntent(AriSoftIntent.DeleteMedia(media.id)) }
                )
            }
        }
    }
}

@Composable
fun MediaItemCard(
    media: GeneratedMedia,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AriSoftSurface)
            .border(1.dp, AriSoftBorder, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (media.type) {
                    MediaType.IMAGE -> "🖼️ Imagine AI"
                    MediaType.AUDIO_MUSIC -> "🎵 Melodie AI"
                    MediaType.AUDIO_SPEECH -> "🗣️ Voce Sintetizată"
                    MediaType.VIDEO -> "🎬 Videoclip AI"
                },
                color = AriSoftCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Șterge", tint = AriSoftTextMuted, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(media.prompt, color = AriSoftTextPrimary, fontSize = 13.sp)

        if (media.type == MediaType.IMAGE) {
            Spacer(Modifier.height(8.dp))
            val imgSource = if (media.localPath.isNotBlank() && File(media.localPath).exists()) {
                File(media.localPath)
            } else {
                media.url
            }
            AsyncImage(
                model = imgSource,
                contentDescription = media.prompt,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(0.8.dp, AriSoftBorder, RoundedCornerShape(12.dp))
            )
        } else if (media.type == MediaType.AUDIO_MUSIC || media.type == MediaType.AUDIO_SPEECH) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AriSoftBlack)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (isPlaying) onStop() else onPlay() },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isPlaying) AriSoftRed else AriSoftGreen)
                        .testTag("play_audio_${media.id}")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Oprește" else "Redă",
                        tint = Color.Black
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        media.metadata["engine"] ?: "Audio generat",
                        color = AriSoftGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (isPlaying) "În curs de redare..." else "Apasă Play pentru audiție",
                        color = AriSoftTextMuted,
                        fontSize = 10.sp
                    )
                }
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = AriSoftGreen)
            }
        } else {
            Spacer(Modifier.height(8.dp))
            val framePathsRaw = media.metadata["frame_paths"].orEmpty()
            val frameFiles = remember(framePathsRaw, media.metadata["preview_path"]) {
                val paths = framePathsRaw.split("|")
                    .map { it.trim() }
                    .filter { it.isNotBlank() && File(it).exists() }
                if (paths.isNotEmpty()) {
                    paths.map { File(it) }
                } else {
                    val previewPath = media.metadata["preview_path"].orEmpty()
                    if (previewPath.isNotBlank() && File(previewPath).exists()) listOf(File(previewPath)) else emptyList()
                }
            }
            var isVideoAnimating by remember { mutableStateOf(true) }
            var currentFrameIdx by remember { mutableIntStateOf(0) }

            if (frameFiles.size > 1 && (isVideoAnimating || isPlaying)) {
                LaunchedEffect(frameFiles.size, isVideoAnimating, isPlaying) {
                    while (isVideoAnimating || isPlaying) {
                        kotlinx.coroutines.delay(125L)
                        currentFrameIdx = (currentFrameIdx + 1) % frameFiles.size
                    }
                }
            }

            if (frameFiles.isNotEmpty()) {
                val activeFile = frameFiles[currentFrameIdx.coerceIn(0, frameFiles.lastIndex)]
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(195.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, AriSoftCyan, RoundedCornerShape(12.dp))
                        .clickable { isVideoAnimating = !isVideoAnimating }
                ) {
                    AsyncImage(
                        model = activeFile,
                        contentDescription = media.prompt,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isVideoAnimating || isPlaying) {
                                "🎬 REDARE VIDEO AI • Cadru ${currentFrameIdx + 1}/${frameFiles.size}"
                            } else {
                                "⏸️ PAUZĂ VIDEO (Apasă pe video pt. Play)"
                            },
                            color = AriSoftCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AriSoftBlack)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Movie, contentDescription = null, tint = AriSoftCyan)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        media.metadata["engine"] ?: "AriSoft Local Video Synthesizer",
                        color = AriSoftGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${media.localPath.substringAfterLast("/")} • ${media.durationSeconds}s (${frameFiles.size.coerceAtLeast(1)} cadre animate)",
                        color = AriSoftTextMuted,
                        fontSize = 10.sp
                    )
                }
                IconButton(
                    onClick = {
                        isVideoAnimating = !isVideoAnimating
                        if (!media.metadata["soundtrack_path"].isNullOrBlank()) {
                            if (isPlaying) onStop() else onPlay()
                        }
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isVideoAnimating || isPlaying) AriSoftRed else AriSoftCyan)
                ) {
                    Icon(
                        imageVector = if (isVideoAnimating || isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Redă sau oprește videoclipul",
                        tint = Color.Black
                    )
                }
            }
        }
    }
}

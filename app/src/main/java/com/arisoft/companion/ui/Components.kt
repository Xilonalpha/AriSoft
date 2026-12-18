package com.arisoft.companion.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.arisoft.companion.AiEngine
import com.arisoft.companion.AriSoftIntent
import com.arisoft.companion.AriSoftTab
import com.arisoft.companion.AriSoftUiState
import com.arisoft.companion.VoiceAssistantState
import com.arisoft.companion.ui.theme.*

// ── Top Bar + Banda Orizontală cu Toate cele 11 Ecrane ────────────
@Composable
fun AriSoftTopBar(
    state: AriSoftUiState,
    onIntent: (AriSoftIntent) -> Unit,
    onMenuClick: () -> Unit
) {
    val context = LocalContext.current
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onIntent(AriSoftIntent.ToggleVoiceAssistant(true))
        } else {
            onIntent(AriSoftIntent.ToggleVoiceOverlay(true))
        }
    }

    Surface(
        color = AriSoftDarkNavy,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMenuClick,
                    modifier = Modifier
                        .size(42.dp)
                        .testTag("drawer_menu_button")
                ) {
                    Icon(
                        Icons.Default.Menu,
                        contentDescription = "Deschide meniul principal",
                        tint = AriSoftTextSecondary
                    )
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(AriSoftBlue, AriSoftPurple))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("E1", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }

                Spacer(Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "AriSoft",
                            color = AriSoftTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AriSoftPurple.copy(alpha = 0.25f))
                                .border(0.5.dp, AriSoftPurple, RoundedCornerShape(6.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                "v2.${state.evolutionCount}",
                                color = AriSoftPurple,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        "${state.activeTab.label} • ${state.selectedEngine.badge}",
                        color = AriSoftTextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(4.dp))

                // ── Butonul Siri-Style "Hei AriSoft" Hands-Free ─────────
                HandsFreeTopButton(
                    state = state,
                    onClick = {
                        if (state.voiceAssistantEnabled) {
                            onIntent(AriSoftIntent.ToggleVoiceOverlay(!state.showVoiceOverlay))
                        } else {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                onIntent(AriSoftIntent.ToggleVoiceAssistant(true))
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    }
                )

                Spacer(Modifier.width(4.dp))

                EngineChip(
                    selected = state.selectedEngine,
                    onToggle = {
                        val next = when (state.selectedEngine) {
                            AiEngine.CLAUDE -> AiEngine.MISTRAL
                            AiEngine.MISTRAL -> AiEngine.LOCAL_LLM
                            AiEngine.LOCAL_LLM -> AiEngine.CLAUDE
                        }
                        onIntent(AriSoftIntent.SwitchEngine(next))
                    }
                )

                IconButton(
                    onClick = { onIntent(AriSoftIntent.NewSession) },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("new_session_button")
                ) {
                    Icon(
                        Icons.Default.AddComment,
                        contentDescription = "Sesiune nouă",
                        tint = AriSoftTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // ── Banda Orizontală Rapidă cu TOATE cele 11 Ecrane (100% Accesibile) ──
            AriSoftAllScreensStrip(
                activeTab = state.activeTab,
                onTabSelect = { tab ->
                    if (state.showVoiceOverlay) {
                        onIntent(AriSoftIntent.ToggleVoiceOverlay(false))
                    }
                    onIntent(AriSoftIntent.SwitchTab(tab))
                }
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(AriSoftBorder)
            )
        }
    }
}

@Composable
fun AriSoftAllScreensStrip(
    activeTab: AriSoftTab,
    onTabSelect: (AriSoftTab) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF080D1A))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(AriSoftTab.entries) { tab ->
            val selected = tab == activeTab
            val icon = when (tab) {
                AriSoftTab.CHAT -> Icons.Default.Chat
                AriSoftTab.AGENT -> Icons.Default.Psychology
                AriSoftTab.CODE -> Icons.Default.Code
                AriSoftTab.MEDIA -> Icons.Default.Palette
                AriSoftTab.MESH -> Icons.Default.Hub
                AriSoftTab.QUANTUM -> Icons.Default.Bolt
                AriSoftTab.OFFLINE_LLM -> Icons.Default.Memory
                AriSoftTab.OS -> Icons.Default.DeveloperBoard
                AriSoftTab.MEMORY -> Icons.Default.Storage
                AriSoftTab.HISTORY -> Icons.Default.History
                AriSoftTab.SETTINGS -> Icons.Default.Settings
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (selected) Brush.linearGradient(listOf(AriSoftBlue.copy(alpha = 0.35f), AriSoftPurple.copy(alpha = 0.35f)))
                        else Brush.linearGradient(listOf(AriSoftSurface, AriSoftSurface))
                    )
                    .border(
                        width = if (selected) 1.dp else 0.6.dp,
                        color = if (selected) AriSoftCyan else AriSoftBorder,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { onTabSelect(tab) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("top_strip_tab_${tab.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = tab.label,
                    tint = if (selected) AriSoftCyan else AriSoftTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = tab.label,
                    color = if (selected) Color.White else AriSoftTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun HandsFreeTopButton(
    state: AriSoftUiState,
    onClick: () -> Unit
) {
    val active = state.voiceAssistantEnabled
    val (bgBrush, borderColor, labelText) = when (state.voiceState) {
        VoiceAssistantState.LISTENING_COMMAND -> Triple(
            Brush.linearGradient(listOf(AriSoftGreen.copy(alpha = 0.35f), AriSoftCyan.copy(alpha = 0.35f))),
            AriSoftGreen,
            "Ascult"
        )
        VoiceAssistantState.SPEAKING -> Triple(
            Brush.linearGradient(listOf(AriSoftPurple.copy(alpha = 0.35f), AriSoftBlue.copy(alpha = 0.35f))),
            AriSoftPurple,
            "Voce"
        )
        VoiceAssistantState.PROCESSING -> Triple(
            Brush.linearGradient(listOf(AriSoftAmber.copy(alpha = 0.30f), AriSoftPurple.copy(alpha = 0.30f))),
            AriSoftAmber,
            "AI..."
        )
        VoiceAssistantState.LISTENING_WAKE_WORD -> Triple(
            Brush.linearGradient(listOf(AriSoftCyan.copy(alpha = 0.25f), AriSoftBlue.copy(alpha = 0.25f))),
            AriSoftCyan,
            "Siri ON"
        )
        VoiceAssistantState.OFF -> Triple(
            Brush.linearGradient(listOf(AriSoftSurfaceHigh, AriSoftSurfaceHigh)),
            AriSoftBorder,
            state.voiceWakePhrase
        )
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bgBrush)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("hei_eva_voice_button"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (active) Icons.Default.Mic else Icons.Default.MicNone,
            contentDescription = "Mod Vocal Hands-Free ${state.voiceWakePhrase}",
            tint = if (active) AriSoftCyan else AriSoftTextSecondary,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = labelText,
            color = if (active) Color.White else AriSoftTextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

// ── Bara Compactă Hands-Free (Când modul Siri e activ în fundal) ──
@Composable
fun SiriHandsFreeStatusBar(
    state: AriSoftUiState,
    onIntent: (AriSoftIntent) -> Unit
) {
    val statusColor = when (state.voiceState) {
        VoiceAssistantState.LISTENING_COMMAND -> AriSoftGreen
        VoiceAssistantState.SPEAKING -> AriSoftPurple
        VoiceAssistantState.PROCESSING -> AriSoftAmber
        VoiceAssistantState.LISTENING_WAKE_WORD -> AriSoftCyan
        VoiceAssistantState.OFF -> AriSoftTextMuted
    }

    Surface(
        color = Color(0xFF10192E),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, statusColor.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .clickable { onIntent(AriSoftIntent.ToggleVoiceOverlay(true)) }
            .testTag("siri_handsfree_status_bar")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (state.voicePartialTranscript.isNotBlank()) {
                    "„${state.voicePartialTranscript}”"
                } else {
                    state.voiceStatusNote
                },
                color = AriSoftTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Panou Siri",
                color = AriSoftCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(AriSoftCyan.copy(alpha = 0.15f))
                    .clickable { onIntent(AriSoftIntent.ToggleVoiceOverlay(true)) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = { onIntent(AriSoftIntent.ToggleVoiceAssistant(false)) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Oprește Hands-Free",
                    tint = AriSoftRed,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

// ── Siri-Style Interactive Voice Assistant Overlay (Scrollabil & Non-Blocant) ──
@Composable
fun SiriVoiceOverlay(
    state: AriSoftUiState,
    onIntent: (AriSoftIntent) -> Unit
) {
    val context = LocalContext.current
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onIntent(AriSoftIntent.ToggleVoiceAssistant(true))
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "siri_orb")
    val basePulse by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val dynamicScale = (basePulse + (state.voiceRmsLevel * 0.35f)).coerceIn(0.88f, 1.45f)

    val (orbPrimary, orbSecondary, stateBadge) = when (state.voiceState) {
        VoiceAssistantState.LISTENING_COMMAND -> Triple(AriSoftGreen, AriSoftCyan, "🟢 TE ASCULT ACTIV — SPUNE COMANDA")
        VoiceAssistantState.SPEAKING -> Triple(AriSoftPurple, AriSoftBlue, "🔊 AriSoft ÎȚI RĂSPUNDE VOCAL")
        VoiceAssistantState.PROCESSING -> Triple(AriSoftAmber, AriSoftPurple, "⚡ SE EXECUTĂ COMANDA TA...")
        VoiceAssistantState.LISTENING_WAKE_WORD -> Triple(AriSoftCyan, AriSoftBlue, "🎙️ MOD HANDS-FREE: STRIGĂ „${state.voiceWakePhrase}”")
        VoiceAssistantState.OFF -> Triple(AriSoftBlue, AriSoftPurple, "⏸️ ASISTENTUL VOCAL ESTE OPRIT")
    }

    // Apăsarea pe fundalul întunecat închide panoul ca să nu blocheze niciodată ecranele
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onIntent(AriSoftIntent.ToggleVoiceOverlay(false)) }
            )
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = AriSoftDarkNavy,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 500.dp)
                .heightIn(max = 620.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {} // Previne închiderea la click în interiorul cardului
                )
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(listOf(orbPrimary, orbSecondary)),
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = orbPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                "AriSoft Hands-Free (Mod Siri)",
                                color = AriSoftTextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                            Text(
                                "Control vocal fără atingerea telefonului",
                                color = AriSoftTextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = { onIntent(AriSoftIntent.ToggleVoiceOverlay(false)) },
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("close_voice_overlay_button")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Închide panoul vocal",
                            tint = AriSoftTextSecondary
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // ── Sfera Siri / AriSoft Animată ──────────────────────
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(116.dp)
                        .clickable {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!hasMic) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                onIntent(AriSoftIntent.TriggerDirectVoiceListen)
                            }
                        }
                        .testTag("siri_orb_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(106.dp)
                            .scale(dynamicScale)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        orbPrimary.copy(alpha = 0.42f),
                                        orbSecondary.copy(alpha = 0.15f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(orbPrimary, orbSecondary, AriSoftPurple)
                                )
                            )
                            .border(2.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (state.voiceState) {
                                VoiceAssistantState.SPEAKING -> Icons.Default.VolumeUp
                                VoiceAssistantState.LISTENING_COMMAND -> Icons.Default.Mic
                                VoiceAssistantState.PROCESSING -> Icons.Default.AutoAwesome
                                else -> Icons.Default.SettingsVoice
                            },
                            contentDescription = "Ascultare vocală",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Badge stare
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(orbPrimary.copy(alpha = 0.15f))
                        .border(1.dp, orbPrimary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stateBadge,
                        color = orbPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = state.voiceStatusNote,
                    color = AriSoftTextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(10.dp))

                // Transcript live + Răspunsul vocal al EVEI
                Surface(
                    color = AriSoftSurfaceHigh,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        val shownInput = state.voicePartialTranscript.ifBlank {
                            state.voiceLastCommand.ifBlank {
                                "Spune: „${state.voiceWakePhrase}, cât e ceasul?”, „${state.voiceWakePhrase}, deschide Wi-Fi” sau „${state.voiceWakePhrase}, câtă baterie mai am?”"
                            }
                        }
                        Text(
                            text = "🗣️ Tu:",
                            color = AriSoftCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = shownInput,
                            color = AriSoftTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )

                        if (state.voiceLastResponse.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = AriSoftBorder)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "🔊 Răspuns AriSoft:",
                                color = AriSoftPurple,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = state.voiceLastResponse,
                                color = AriSoftTextSecondary,
                                fontSize = 12.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Comutatoare Hands-Free & Cuvânt de trezire ("Hei AriSoft")
                Surface(
                    color = AriSoftSurface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Ascultare Hands-Free Continuă",
                                    color = AriSoftTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Ascultă în fundal cât timp folosești aplicația",
                                    color = AriSoftTextMuted,
                                    fontSize = 11.sp
                                )
                            }
                            Switch(
                                checked = state.voiceAssistantEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        val hasMic = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            onIntent(AriSoftIntent.ToggleVoiceAssistant(true))
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    } else {
                                        onIntent(AriSoftIntent.ToggleVoiceAssistant(false))
                                    }
                                },
                                modifier = Modifier.testTag("handsfree_master_switch")
                            )
                        }

                        HorizontalDivider(color = AriSoftBorder, modifier = Modifier.padding(vertical = 4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Activare prin „${state.voiceWakePhrase}”",
                                    color = AriSoftTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    if (state.voiceRequireWakeWord)
                                        "Execută când strigi „${state.voiceWakePhrase}” (ca Siri)"
                                    else
                                        "Ascultare directă: execută orice propoziție",
                                    color = AriSoftTextMuted,
                                    fontSize = 11.sp
                                )
                            }
                            Switch(
                                checked = state.voiceRequireWakeWord,
                                onCheckedChange = { onIntent(AriSoftIntent.ToggleWakeWordRequirement(it)) },
                                modifier = Modifier.testTag("wake_word_switch")
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Transcriere offline la întrerupere")
                        Text("Sherpa-ONNX, dacă modelul local este instalat. Motorul Android rămâne principal.")
                    }
                    androidx.compose.material3.Switch(
                        checked = state.offlineBargeInTranscriptionEnabled,
                        onCheckedChange = { onIntent(AriSoftIntent.ToggleOfflineBargeInTranscription(it)) }
                    )
                }

                var wakeDraft by remember(state.voiceWakePhrase) { mutableStateOf(state.voiceWakePhrase) }
                val wakeValid = com.arisoft.companion.WakePhrase.valid(wakeDraft)
                OutlinedTextField(
                    value = wakeDraft,
                    onValueChange = { wakeDraft = it.take(60) },
                    label = { Text("Expresie de activare vocală") },
                    supportingText = { Text("Ex.: Hei Luna, Jarvis sau Salut Alex") },
                    singleLine = true,
                    isError = !wakeValid,
                    modifier = Modifier.fillMaxWidth().testTag("wake_phrase_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = wakeValid, onClick = {
                        onIntent(AriSoftIntent.SetWakePhrase(wakeDraft))
                    }) { Text("Salvează") }
                    TextButton(onClick = {
                        wakeDraft = com.arisoft.companion.WakePhrase.DEFAULT
                        onIntent(AriSoftIntent.SetWakePhrase(wakeDraft))
                    }) { Text("Implicit") }
                }

                // ── Testare Rapidă Comenzi Vocale ──
                Text(
                    text = "⚡ Simulare rapidă comandă vocală „${state.voiceWakePhrase}”:",
                    color = AriSoftTextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))

                val sampleCommands = listOf(
                    "${state.voiceWakePhrase}, cât e ceasul și în ce an suntem?",
                    "${state.voiceWakePhrase}, câtă baterie și memorie RAM mai am?",
                    "${state.voiceWakePhrase}, deschide setările Wi-Fi",
                    "${state.voiceWakePhrase}, generează o imagine cu un oraș futurist în 2026",
                    "${state.voiceWakePhrase}, compune o melodie electronică",
                    "${state.voiceWakePhrase}, scrie un cod Python care calculează numerele prime"
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sampleCommands.forEach { phrase ->
                        AssistChip(
                            onClick = { onIntent(AriSoftIntent.SimulateVoiceCommand(phrase)) },
                            label = {
                                Text(
                                    phrase,
                                    fontSize = 11.sp,
                                    color = AriSoftCyan
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = AriSoftCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onIntent(AriSoftIntent.ToggleVoiceOverlay(false)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Închide panoul", color = AriSoftTextSecondary, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                onIntent(AriSoftIntent.TriggerDirectVoiceListen)
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AriSoftBlue),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ascultă acum", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ── Engine Toggle Chip ────────────────────────────────────────────
@Composable
fun EngineChip(selected: AiEngine, onToggle: () -> Unit) {
    val (bg, border, textColor) = when (selected) {
        AiEngine.CLAUDE -> Triple(AriSoftBlue.copy(alpha = 0.18f), AriSoftBlue, AriSoftBlueBright)
        AiEngine.MISTRAL -> Triple(AriSoftCyan.copy(alpha = 0.15f), AriSoftCyan, AriSoftCyan)
        AiEngine.LOCAL_LLM -> Triple(AriSoftGreen.copy(alpha = 0.18f), AriSoftGreen, AriSoftGreen)
    }
    val label = when (selected) {
        AiEngine.CLAUDE -> "Claude"
        AiEngine.MISTRAL -> "Mistral"
        AiEngine.LOCAL_LLM -> "Local LLM"
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("engine_toggle_chip"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(textColor)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

// ── Bottom Navigation (Top 5 Primary Tabs + Drawer for all 11) ─────
@Composable
fun AriSoftBottomBar(activeTab: AriSoftTab, onTabSelect: (AriSoftTab) -> Unit) {
    val primaryTabs = listOf(
        AriSoftTab.CHAT,
        AriSoftTab.AGENT,
        AriSoftTab.CODE,
        AriSoftTab.MEDIA,
        AriSoftTab.QUANTUM
    )
    NavigationBar(
        containerColor = AriSoftDarkNavy,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = AriSoftBorder)
    ) {
        primaryTabs.forEach { tab ->
            val selected = tab == activeTab
            NavigationBarItem(
                selected = selected,
                onClick = { onTabSelect(tab) },
                modifier = Modifier.testTag("bottom_tab_${tab.name.lowercase()}"),
                icon = {
                    Icon(
                        imageVector = when (tab) {
                            AriSoftTab.CHAT -> Icons.Default.Chat
                            AriSoftTab.AGENT -> Icons.Default.Psychology
                            AriSoftTab.CODE -> Icons.Default.Code
                            AriSoftTab.MEDIA -> Icons.Default.AutoAwesome
                            AriSoftTab.QUANTUM -> Icons.Default.Bolt
                            else -> Icons.Default.Settings
                        },
                        contentDescription = tab.label,
                        modifier = Modifier.size(20.dp)
                    )
                },
                label = {
                    Text(
                        tab.label,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = AriSoftBlue,
                    selectedTextColor = AriSoftBlue,
                    unselectedIconColor = AriSoftTextMuted,
                    unselectedTextColor = AriSoftTextMuted,
                    indicatorColor = AriSoftBlue.copy(alpha = 0.15f)
                )
            )
        }
    }
}

// ── Auto-Genesis Notification Banner ─────────────────────────────
@Composable
fun GenesisNotificationBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        color = Color(0xFF1A2E1A),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, AriSoftGreen.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                message,
                color = AriSoftGreen,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(28.dp)
                    .testTag("dismiss_notification_button")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Închide notificarea", tint = AriSoftGreen, modifier = Modifier.size(15.dp))
            }
        }
    }
}

// ── Error Banner ──────────────────────────────────────────────────
@Composable
fun ErrorBanner(error: String, onDismiss: () -> Unit) {
    Surface(
        color = Color(0xFF2E1218),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, AriSoftRed.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = "Eroare", tint = AriSoftRed, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                error,
                color = AriSoftRed,
                fontSize = 12.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(28.dp)
                    .testTag("dismiss_error_button")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Închide eroarea", tint = AriSoftRed, modifier = Modifier.size(14.dp))
            }
        }
    }
}

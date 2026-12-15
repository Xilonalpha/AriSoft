package com.arisoft.companion.ui.screens

import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arisoft.companion.engines.AriSoftAccessibilityService
import com.arisoft.companion.engines.GameBotMode
import com.arisoft.companion.engines.MediaProjectionVisionEngine
import com.arisoft.companion.engines.OsOrchestratorEngine
import com.arisoft.companion.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun OsScreen(osEngine: OsOrchestratorEngine) {
    val context = LocalContext.current
    var telemetry by remember { mutableStateOf(osEngine.getDeviceTelemetry()) }
    var shellCmd by remember { mutableStateOf("getprop ro.product.model && uname -a") }
    var shellOutput by remember { mutableStateOf("") }
    var appSearch by remember { mutableStateOf("") }
    var otpStatus by remember { mutableStateOf("") }

    // WhatsApp & YouTube Direct Controls
    var waRecipient by remember { mutableStateOf("") }
    var waMessage by remember { mutableStateOf("") }
    var waStatus by remember { mutableStateOf("") }
    var ytQuery by remember { mutableStateOf("") }
    var ytStatus by remember { mutableStateOf("") }

    // Game Bot, MediaProjection & Screen Vision State
    val isGameBotRunning by osEngine.isGameBotRunning.collectAsState()
    val gameBotStatus by osEngine.gameBotStatus.collectAsState()
    val gameBotActions by osEngine.gameBotActionsCount.collectAsState()
    val activeGameMode by osEngine.activeGameMode.collectAsState()
    val liveGameState by osEngine.liveGameState.collectAsState()
    val visionReport by osEngine.lastScreenVisionReport.collectAsState()
    val isAccessibilityActive by AriSoftAccessibilityService.isServiceConnected.collectAsState()
    val isMediaProjectionActive by MediaProjectionVisionEngine.isMediaProjectionActive.collectAsState()
    val projectedFramesCount by MediaProjectionVisionEngine.framesCapturedCount.collectAsState()
    val latestVisionAnalysis by MediaProjectionVisionEngine.latestVisionAnalysis.collectAsState()

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            osEngine.startMediaProjection(result.resultCode, result.data!!)
        }
    }

    var targetGameInput by remember { mutableStateOf("") }
    var selectedGameMode by remember { mutableStateOf(activeGameMode) }

    val allApps = remember { osEngine.getInstalledApps() }
    val scope = rememberCoroutineScope()

    val filteredApps = remember(allApps, appSearch) {
        if (appSearch.isBlank()) allApps.take(20)
        else allApps.filter {
            it.appName.contains(appSearch, ignoreCase = true) ||
                it.packageName.contains(appSearch, ignoreCase = true)
        }.take(20)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── 1. Header & Hardware Telemetry ─────────────────────────
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DeveloperBoard, contentDescription = null, tint = AriSoftCyan, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("AriSoft Deep OS Orchestrator", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${telemetry.model} • ${telemetry.androidVersion}",
                        color = AriSoftTextSecondary,
                        fontSize = 11.sp
                    )
                }
                IconButton(
                    onClick = { telemetry = osEngine.getDeviceTelemetry() },
                    modifier = Modifier.testTag("refresh_telemetry_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reîmprospătează telemetria", tint = AriSoftCyan)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryBox(
                    title = "Baterie",
                    value = "${telemetry.batteryPercent}%",
                    sub = "${telemetry.batteryTempC}°C ${if (telemetry.isCharging) "⚡" else ""}",
                    color = AriSoftGreen,
                    modifier = Modifier.weight(1f)
                )
                TelemetryBox(
                    title = "Memorie RAM",
                    value = "${telemetry.ramUsedMb} MB",
                    sub = "din ${telemetry.ramTotalMb} MB",
                    color = AriSoftBlue,
                    modifier = Modifier.weight(1f)
                )
                TelemetryBox(
                    title = "Stocare Liberă",
                    value = "${"%.1f".format(telemetry.storageFreeGb)} GB",
                    sub = "din ${"%.0f".format(telemetry.storageTotalGb)} GB",
                    color = AriSoftPurple,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // ── 2. Viziune Ecran în Timp Real (Live Screen Vision) ──────
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AriSoftSurface)
                    .border(
                        1.dp,
                        if (isAccessibilityActive) AriSoftGreen else AriSoftCyan,
                        RoundedCornerShape(14.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Visibility, contentDescription = null, tint = AriSoftCyan, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("👁️ Viziune Ecran în Timp Real (Live Screen Vision)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            if (isAccessibilityActive)
                                "🟢 Serviciu Global Activ — AriSoft vede orice aplicație și joc de pe telefon în timp real"
                            else
                                "🟡 Vedere internă activă — apasă „Activează Serviciu Global” pentru vedere în alte aplicații/jocuri",
                            color = if (isAccessibilityActive) AriSoftGreen else AriSoftTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { osEngine.inspectLiveScreen("Scanare declanșată din OS Control") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("scan_live_screen_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = AriSoftCyan)
                    ) {
                        Icon(Icons.Default.Scanner, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scanează Ecranul Acum", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = { osEngine.openAccessibilitySettings() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_accessibility_settings_button")
                    ) {
                        Text("Activează Serviciu Global", fontSize = 11.sp, color = AriSoftCyan)
                    }
                }

                if (visionReport.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                            .padding(10.dp)
                    ) {
                        Text(
                            visionReport,
                            color = AriSoftCyan,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }

        // ── 2.5. MediaProjection API & AI Vision Game UI Analyzer ───
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AriSoftSurface)
                    .border(
                        1.dp,
                        if (isMediaProjectionActive) AriSoftGreen else AriSoftBlue,
                        RoundedCornerShape(14.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CastConnected, contentDescription = null, tint = AriSoftCyan, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "📡 MediaProjection API & AI Vision Game Analyzer",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            if (isMediaProjectionActive)
                                "🟢 VirtualDisplay 60-FPS Activ ($projectedFramesCount cadre) • Detectează Butoane, Health Bars & Starea Jocului"
                            else
                                "🟡 Mod Hybrid (Accessibility Screenshot activ) — pornește MediaProjection pt. flux video 60-FPS în AI Vision",
                            color = if (isMediaProjectionActive) AriSoftGreen else AriSoftTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (isMediaProjectionActive) {
                                osEngine.stopMediaProjection()
                            } else {
                                runCatching {
                                    val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                    mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_media_projection_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isMediaProjectionActive) AriSoftRed else AriSoftBlue
                        )
                    ) {
                        Icon(
                            if (isMediaProjectionActive) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isMediaProjectionActive) "Oprește MediaProjection" else "Activează MediaProjection",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                osEngine.triggerAiVisionFrameAnalysis()
                                osEngine.inspectLiveScreen("Analiză AI Vision declanșată manual")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("analyze_ai_vision_frame_button")
                    ) {
                        Text("Analizează UI Joc (AI Vision)", fontSize = 11.sp, color = AriSoftCyan)
                    }
                }

                // Telemetrie Vizuală Joc: Stare Joc + Bare de Viață (HP) + Butoane Detectate
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0A0F1A))
                        .border(0.7.dp, AriSoftBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "🎯 Stare Joc: ${latestVisionAnalysis.gameState.displayName}",
                            color = Color(latestVisionAnalysis.gameState.badgeColorHex),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            "${latestVisionAnalysis.frameWidth}x${latestVisionAnalysis.frameHeight}",
                            color = AriSoftTextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    VisionMetricBar(
                        label = "❤️ Health Bar Jucător (HP)",
                        percent = latestVisionAnalysis.healthBars.playerHpPercent,
                        barColor = if (latestVisionAnalysis.healthBars.isLowHealthCritical) AriSoftRed else AriSoftGreen
                    )
                    VisionMetricBar(
                        label = "👹 Health Bar Inamic / Boss",
                        percent = latestVisionAnalysis.healthBars.enemyOrBossHpPercent,
                        barColor = AriSoftRed
                    )
                    VisionMetricBar(
                        label = "⚡ Scut / Nitro / Elixir",
                        percent = latestVisionAnalysis.healthBars.secondaryBarPercent,
                        barColor = AriSoftCyan
                    )

                    Text(
                        text = latestVisionAnalysis.aiVisionDirective,
                        color = AriSoftCyan,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )

                    if (latestVisionAnalysis.detectedButtons.isNotEmpty()) {
                        Text(
                            "🔘 Butoane UI Joc Identificate (${latestVisionAnalysis.detectedButtons.size}):",
                            color = AriSoftTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        latestVisionAnalysis.detectedButtons.take(4).forEach { btn ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(AriSoftSurface)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${btn.label} • (${btn.centerX.toInt()}, ${btn.centerY.toInt()})",
                                    color = Color.White,
                                    fontSize = 11.sp
                                )
                                Text(
                                    "${(btn.confidence * 100).toInt()}% conf",
                                    color = AriSoftGreen,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── 3. Autopilot Jocuri Mobile (Autonomous Game Bot) ────────
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AriSoftSurface)
                    .border(
                        1.dp,
                        if (isGameBotRunning) AriSoftGreen else AriSoftPurple,
                        RoundedCornerShape(14.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SportsEsports, contentDescription = null, tint = AriSoftPurple, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🎮 Autopilot Jocuri Mobile (Joacă în Locul Tău)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            gameBotStatus,
                            color = if (isGameBotRunning) AriSoftGreen else AriSoftTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    if (isGameBotRunning) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AriSoftGreen.copy(alpha = 0.2f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("$gameBotActions mutări", color = AriSoftGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Banner Viziune Meniu Jocuri Instalate (Pixel Screenshot + UI Tree)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isAccessibilityActive) AriSoftGreen.copy(alpha = 0.12f) else AriSoftRed.copy(alpha = 0.14f))
                        .border(
                            0.8.dp,
                            if (isAccessibilityActive) AriSoftGreen else AriSoftRed,
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isAccessibilityActive) {
                            "🟢 Viziune Meniu & Pixel Screenshot ACTIVĂ: AriSoft vede butoanele PLAY / START / BATTLE din meniul jocurilor instalate și joacă autonom."
                        } else {
                            "⚠️ Pentru ca AriSoft să vadă meniul jocului instalat și să apese pe PLAY / START în alte aplicații, activează serviciul din Accesibilitate:"
                        },
                        color = if (isAccessibilityActive) AriSoftGreen else AriSoftTextPrimary,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isAccessibilityActive) {
                        Button(
                            onClick = { osEngine.openAccessibilitySettings() },
                            colors = ButtonDefaults.buttonColors(containerColor = AriSoftCyan),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Activează", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                OutlinedTextField(
                    value = targetGameInput,
                    onValueChange = { targetGameInput = it },
                    placeholder = { Text("Nume joc de pe telefon (ex: Subway Surfers, Candy Crush, PUBG) sau lasă liber...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("game_bot_target_input"),
                    singleLine = true
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(GameBotMode.entries) { mode ->
                        val active = mode == selectedGameMode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) AriSoftPurple.copy(alpha = 0.25f) else AriSoftBlack)
                                .border(0.8.dp, if (active) AriSoftPurple else AriSoftBorder, RoundedCornerShape(10.dp))
                                .clickable { selectedGameMode = mode }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(mode.displayName, color = if (active) AriSoftTextPrimary else AriSoftTextSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            osEngine.startGameAutopilot(targetGameInput, selectedGameMode)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("start_game_bot_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = AriSoftGreen)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Joacă în Locul Meu", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    if (isGameBotRunning) {
                        Button(
                            onClick = { osEngine.stopGameAutopilot() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("stop_game_bot_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = AriSoftRed)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Oprește Autopilot", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                // ── ARENA VIZUALĂ INTERACTIVĂ AI JOCURI LIVE (60 FPS) ──
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF060A14))
                        .border(1.dp, if (isGameBotRunning) AriSoftCyan else AriSoftBorder, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "🕹️ ${liveGameState.gameTitle}",
                            color = AriSoftCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Scor: ${liveGameState.score} • 💰 ${liveGameState.coins} • Combo x${liveGameState.combo}",
                            color = AriSoftGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Boss HP Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("BOSS HP:", color = AriSoftRed, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(
                            progress = { (liveGameState.bossHpPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = AriSoftRed,
                            trackColor = AriSoftSurfaceHigh
                        )
                        Text("${liveGameState.bossHpPercent.toInt()}%", color = AriSoftTextSecondary, fontSize = 10.sp)
                    }

                    // 3-Lane Interactive Game Canvas
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(185.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF04070F))
                            .border(0.8.dp, AriSoftBorder, RoundedCornerShape(10.dp))
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val laneW = w / 3f

                            // Liniile separatoare pentru cele 3 culoare
                            for (lane in 1..2) {
                                drawLine(
                                    color = Color(0xFF1E325C),
                                    start = Offset(lane * laneW, 0f),
                                    end = Offset(lane * laneW, h),
                                    strokeWidth = 2f
                                )
                            }

                            // Linii orizontale în mișcare (efect viteză 3D)
                            val scrollOffset = ((liveGameState.score * 4) % 45).toFloat()
                            var gy = scrollOffset
                            while (gy < h) {
                                drawLine(
                                    color = Color(0xFF11203D),
                                    start = Offset(0f, gy),
                                    end = Offset(w, gy),
                                    strokeWidth = 1f
                                )
                                gy += 45f
                            }

                            // Obstacole și Monede Bonus
                            for (obs in liveGameState.obstacles) {
                                val cx = obs.lane * laneW + laneW * 0.5f
                                val cy = obs.yProgress * h
                                if (obs.isCoin) {
                                    // Monedă Bonus (Auriu)
                                    drawCircle(
                                        color = Color(0xFFFFD600),
                                        radius = 13f,
                                        center = Offset(cx, cy)
                                    )
                                } else {
                                    // Obstacol periculos (Roșu Neon)
                                    drawRoundRect(
                                        color = Color(0xFFFF2E54),
                                        topLeft = Offset(cx - laneW * 0.32f, cy - 14f),
                                        size = Size(laneW * 0.64f, 28f),
                                        cornerRadius = CornerRadius(8f, 8f)
                                    )
                                }
                            }

                            // Jucătorul AI AriSoft pe culoarul activ
                            val playerCx = liveGameState.playerLane * laneW + laneW * 0.5f
                            val playerCy = h * 0.82f
                            // Halo energetic
                            drawCircle(
                                color = Color(0x5500E5FF),
                                radius = 26f,
                                center = Offset(playerCx, playerCy)
                            )
                            // Navă / Avatar AI AriSoft
                            val shipPath = Path().apply {
                                moveTo(playerCx, playerCy - 20f)
                                lineTo(playerCx - 18f, playerCy + 16f)
                                lineTo(playerCx, playerCy + 8f)
                                lineTo(playerCx + 18f, playerCy + 16f)
                                close()
                            }
                            drawPath(path = shipPath, color = Color(0xFF00F5D4))
                        }
                    }

                    Text(
                        "🤖 Decizie AI: ${liveGameState.lastAiDecision}",
                        color = AriSoftCyan,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )

                    // Butoane de control manual / asistat în Arena Jocului
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { osEngine.manualMoveLane(-1) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("⬅️ Stânga", fontSize = 11.sp, color = AriSoftCyan)
                        }
                        OutlinedButton(
                            onClick = { osEngine.manualJumpOrAttack() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("⚡ Atac / Salt", fontSize = 11.sp, color = AriSoftGreen)
                        }
                        OutlinedButton(
                            onClick = { osEngine.manualMoveLane(1) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Dreapta ➡️", fontSize = 11.sp, color = AriSoftCyan)
                        }
                    }
                }
            }
        }

        // ── 4. WhatsApp Direct & YouTube Music Launcher ─────────────
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AriSoftSurface)
                    .border(1.dp, AriSoftBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("💬 Mesaj Rapid WhatsApp & 🎵 Muzică YouTube", fontWeight = FontWeight.Bold, fontSize = 14.sp)

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = waRecipient,
                        onValueChange = { waRecipient = it },
                        placeholder = { Text("Persoană / Tel (ex: Andrei / 0722...)") },
                        modifier = Modifier
                            .weight(0.45f)
                            .testTag("whatsapp_recipient_input"),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = waMessage,
                        onValueChange = { waMessage = it },
                        placeholder = { Text("Mesaj WhatsApp...") },
                        modifier = Modifier
                            .weight(0.55f)
                            .testTag("whatsapp_message_input"),
                        singleLine = true
                    )
                }

                Button(
                    onClick = {
                        val recipient = waRecipient
                        val message = waMessage
                        scope.launch { waStatus = osEngine.sendWhatsAppMessage(recipient, message) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("send_whatsapp_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = AriSoftGreen)
                ) {
                    Icon(Icons.Default.Send, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trimite Mesaj pe WhatsApp", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                if (waStatus.isNotBlank()) {
                    Text(waStatus, color = AriSoftGreen, fontSize = 11.sp)
                }

                HorizontalDivider(color = AriSoftBorder, modifier = Modifier.padding(vertical = 4.dp))

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ytQuery,
                        onValueChange = { ytQuery = it },
                        placeholder = { Text("Melodie / Artist pe YouTube (ex: Coldplay, Sub Pielea Mea)...") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("youtube_query_input"),
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            val query = ytQuery
                            scope.launch { ytStatus = osEngine.playOnYouTube(query) }
                        },
                        modifier = Modifier.testTag("play_youtube_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = AriSoftRed)
                    ) {
                        Icon(Icons.Default.PlayCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("YouTube", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                if (ytStatus.isNotBlank()) {
                    Text(ytStatus, color = AriSoftCyan, fontSize = 11.sp)
                }
            }
        }

        // ── 5. Quick OS Actions & 2FA SMS Extractor ────────────────
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AriSoftSurface)
                    .border(1.dp, AriSoftBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("⚡ Acțiuni Sistem & Automatizare", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { osEngine.openSystemSettings("wifi") }, modifier = Modifier.weight(1f)) {
                        Text("Wi-Fi", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { osEngine.openSystemSettings("bluetooth") }, modifier = Modifier.weight(1f)) {
                        Text("Bluetooth", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { osEngine.openSystemSettings("battery") }, modifier = Modifier.weight(1f)) {
                        Text("Baterie", fontSize = 11.sp)
                    }
                }
                Button(
                    onClick = {
                        val code = osEngine.extractLatest2faCodeFromSms()
                        otpStatus = code ?: "Nu s-a găsit niciun cod 2FA recent în SMS (sau permisiunea SMS nu e acordată)."
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("extract_2fa_sms_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = AriSoftAmber)
                ) {
                    Icon(Icons.Default.Sms, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Extrage Ultimul Cod 2FA / OTP din SMS", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                if (otpStatus.isNotBlank()) {
                    Text(otpStatus, color = AriSoftCyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // ── 6. Android Shell Terminal ──────────────────────────────
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AriSoftSurface)
                    .border(1.dp, AriSoftBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("💻 Terminal Shell Android (Local)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = shellCmd,
                        onValueChange = { shellCmd = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("os_shell_input"),
                        singleLine = true,
                        placeholder = { Text("Comandă shell (ex: df -h, top -n 1, getprop)") }
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                shellOutput = osEngine.executeShellCommand(shellCmd)
                            }
                        },
                        modifier = Modifier.testTag("os_shell_exec_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = AriSoftGreen)
                    ) {
                        Text("Execută", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
                if (shellOutput.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                            .padding(10.dp)
                    ) {
                        Text(
                            shellOutput.take(1500),
                            color = AriSoftGreen,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // ── 7. App Launcher ────────────────────────────────────────
        item {
            Text("🚀 Lansator Rapid Aplicații (${allApps.size} instalate)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = appSearch,
                onValueChange = { appSearch = it },
                placeholder = { Text("Caută aplicație...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("os_app_search_input"),
                singleLine = true
            )
        }

        items(filteredApps, key = { it.packageName }) { app ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AriSoftSurface)
                    .border(0.6.dp, AriSoftBorder, RoundedCornerShape(10.dp))
                    .clickable { osEngine.launchApp(app.packageName) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Apps, contentDescription = null, tint = AriSoftBlue, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(app.appName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(app.packageName, color = AriSoftTextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
                Icon(Icons.Default.OpenInNew, contentDescription = "Deschide", tint = AriSoftCyan, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun TelemetryBox(title: String, value: String, sub: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AriSoftSurface)
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = AriSoftTextSecondary, fontSize = 11.sp)
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(sub, color = AriSoftTextMuted, fontSize = 10.sp)
    }
}

@Composable
fun VisionMetricBar(label: String, percent: Float, barColor: Color) {
    val safePct = percent.coerceIn(0f, 100f)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = AriSoftTextSecondary, fontSize = 10.sp)
            Text("${safePct.toInt()}%", color = barColor, fontWeight = FontWeight.Bold, fontSize = 10.sp)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF1E293B))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safePct / 100f)
                    .fillMaxHeight()
                    .background(barColor)
            )
        }
    }
}

package com.arisoft.companion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arisoft.companion.AriSoftIntent
import com.arisoft.companion.AriSoftTab
import com.arisoft.companion.AriSoftViewModel
import com.arisoft.companion.quantum.QuantumContextScreen
import com.arisoft.companion.ui.screens.*
import com.arisoft.companion.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun MainScreen(viewModel: AriSoftViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // BackHandler pentru inchiderea overlay-ului vocal, a sertarului de navigatie sau revenirea in Chat
    BackHandler(enabled = state.showVoiceOverlay || drawerState.isOpen || state.activeTab != AriSoftTab.CHAT) {
        when {
            state.showVoiceOverlay -> viewModel.onIntent(AriSoftIntent.ToggleVoiceOverlay(false))
            drawerState.isOpen -> scope.launch { drawerState.close() }
            else -> viewModel.onIntent(AriSoftIntent.SwitchTab(AriSoftTab.CHAT))
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = AriSoftDarkNavy,
                drawerContentColor = AriSoftTextPrimary,
                modifier = Modifier.width(300.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Text(
                            "AriSoft v2.${state.evolutionCount}",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = AriSoftCyan
                        )
                        Text(
                            "Companion AI Complet • 9 Motoare + Mod Siri",
                            fontSize = 12.sp,
                            color = AriSoftTextSecondary
                        )
                    }

                    HorizontalDivider(color = AriSoftBorder, modifier = Modifier.padding(vertical = 6.dp))

                    AriSoftTab.entries.forEach { tab ->
                        val selected = state.activeTab == tab
                        NavigationDrawerItem(
                            label = {
                                Column {
                                    Text(tab.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                                    Text(tab.subtitle, fontSize = 10.sp, color = AriSoftTextMuted)
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = when (tab) {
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
                                    },
                                    contentDescription = tab.label
                                )
                            },
                            selected = selected,
                            onClick = {
                                viewModel.onIntent(AriSoftIntent.SwitchTab(tab))
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                .testTag("drawer_item_${tab.name.lowercase()}"),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = AriSoftBlue.copy(alpha = 0.2f),
                                selectedIconColor = AriSoftCyan,
                                selectedTextColor = AriSoftTextPrimary,
                                unselectedIconColor = AriSoftTextSecondary,
                                unselectedTextColor = AriSoftTextSecondary
                            )
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = AriSoftBlack,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                AriSoftTopBar(
                    state = state,
                    onIntent = viewModel::onIntent,
                    onMenuClick = { scope.launch { drawerState.open() } }
                )
            },
            bottomBar = {
                AriSoftBottomBar(
                    activeTab = state.activeTab,
                    onTabSelect = {
                        if (state.showVoiceOverlay) {
                            viewModel.onIntent(AriSoftIntent.ToggleVoiceOverlay(false))
                        }
                        viewModel.onIntent(AriSoftIntent.SwitchTab(it))
                    }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .background(AriSoftBlack)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {

                    // ── Siri-Style Hands-Free Floating Status Bar ──────
                    AnimatedVisibility(
                        visible = state.voiceAssistantEnabled && !state.showVoiceOverlay,
                        enter = slideInVertically { -it } + fadeIn(),
                        exit = slideOutVertically { -it } + fadeOut()
                    ) {
                        SiriHandsFreeStatusBar(
                            state = state,
                            onIntent = viewModel::onIntent
                        )
                    }

                    // ── Auto-Genesis Notification Banner ───────────────
                    AnimatedVisibility(
                        visible = state.genesisNotification != null,
                        enter = slideInVertically { -it } + fadeIn(),
                        exit = slideOutVertically { -it } + fadeOut()
                    ) {
                        state.genesisNotification?.let { note ->
                            GenesisNotificationBanner(
                                message = note,
                                onDismiss = { viewModel.onIntent(AriSoftIntent.DismissNotification) }
                            )
                        }
                    }

                    // ── Error Banner ───────────────────────────────────
                    AnimatedVisibility(
                        visible = state.error != null,
                        enter = slideInVertically { -it } + fadeIn(),
                        exit = slideOutVertically { -it } + fadeOut()
                    ) {
                        state.error?.let { err ->
                            ErrorBanner(
                                error = err,
                                onDismiss = { viewModel.onIntent(AriSoftIntent.DismissError) }
                            )
                        }
                    }

                    // ── Main Content per Tab (Toate cele 11 Ecrane) ────
                    Box(modifier = Modifier.weight(1f)) {
                        when (state.activeTab) {
                            AriSoftTab.CHAT -> ChatScreen(state = state, onIntent = viewModel::onIntent)
                            AriSoftTab.AGENT -> AgentScreen(state = state, onIntent = viewModel::onIntent)
                            AriSoftTab.CODE -> CodeScreen(state = state, onIntent = viewModel::onIntent)
                            AriSoftTab.MEDIA -> MediaScreen(state = state, onIntent = viewModel::onIntent)
                            AriSoftTab.MESH -> MeshScreen(
                                state = state,
                                swarmManager = viewModel.swarmMeshManager,
                                onIntent = viewModel::onIntent
                            )
                            AriSoftTab.QUANTUM -> QuantumContextScreen(
                                engine = viewModel.quantumEngine,
                                onAdoptPrecomputedToChat = { precomputed ->
                                    viewModel.onIntent(AriSoftIntent.SwitchTab(AriSoftTab.CHAT))
                                    viewModel.onIntent(AriSoftIntent.SendMessage(precomputed))
                                }
                            )
                            AriSoftTab.OFFLINE_LLM -> OfflineLlmScreen(
                                state = state,
                                engine = viewModel.offlineLlmEngine,
                                onIntent = viewModel::onIntent
                            )
                            AriSoftTab.OS -> OsScreen(osEngine = viewModel.osOrchestratorEngine)
                            AriSoftTab.MEMORY -> MemoryScreen(state = state, onIntent = viewModel::onIntent)
                            AriSoftTab.HISTORY -> HistoryScreen(state = state, onIntent = viewModel::onIntent)
                            AriSoftTab.SETTINGS -> SettingsScreen(state = state, onIntent = viewModel::onIntent)
                        }
                    }
                }

                // ── Siri-Style Interactive Voice Overlay ───────────────
                AnimatedVisibility(
                    visible = state.showVoiceOverlay,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    SiriVoiceOverlay(
                        state = state,
                        onIntent = viewModel::onIntent
                    )
                }
            }
        }
    }
}

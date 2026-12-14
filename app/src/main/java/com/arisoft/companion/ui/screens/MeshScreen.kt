package com.arisoft.companion.ui.screens

import androidx.compose.runtime.Composable
import com.arisoft.companion.AriSoftIntent
import com.arisoft.companion.AriSoftUiState
import com.arisoft.companion.mesh.MeshNetworkScreen
import com.arisoft.companion.mesh.SwarmMeshManager

@Composable
fun MeshScreen(
    state: AriSoftUiState,
    swarmManager: SwarmMeshManager,
    onIntent: (AriSoftIntent) -> Unit
) {
    MeshNetworkScreen(
        swarmManager = swarmManager,
        blePeers = state.meshPeers,
        bleMessages = state.meshMessages,
        onSendBleMessage = { msg -> onIntent(AriSoftIntent.SendMeshMessage(msg)) }
    )
}

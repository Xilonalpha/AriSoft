package com.arisoft.companion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arisoft.companion.AiEngine
import com.arisoft.companion.AriSoftIntent
import com.arisoft.companion.AriSoftTab
import com.arisoft.companion.AriSoftUiState
import com.arisoft.companion.engines.OfflineLlmEngine
import com.arisoft.companion.ui.theme.*

@Composable
fun OfflineLlmScreen(
    state: AriSoftUiState,
    engine: OfflineLlmEngine,
    onIntent: (AriSoftIntent) -> Unit
) {
    val catalog by engine.catalog.collectAsState()
    val importScope = rememberCoroutineScope()
    var importStatus by remember { mutableStateOf("") }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importScope.launch {
            importStatus = "Import GGUF…"
            try {
                val id = engine.importModel(uri)
                onIntent(AriSoftIntent.SelectOfflineModel(id))
                importStatus = "Model importat"
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { importStatus = e.message ?: "Import eșuat" }
            catch (e: LinkageError) { importStatus = "Runtime nativ indisponibil" }
        }
    }
    val isLoaded by engine.isLoaded.collectAsState()
    val progress by engine.loadProgress.collectAsState()
    val currentModel by engine.currentModel.collectAsState()
    val tps by engine.tokensPerSecond.collectAsState()

    var installedSizes by remember { mutableStateOf<Map<String, Long>?>(null) }
    
    var deleteId by remember { mutableStateOf<String?>(null) }
    var inventoryRevision by remember { mutableStateOf(0) }
    LaunchedEffect(engine, isLoaded, catalog, inventoryRevision) { installedSizes = engine.installedModelSizes() }
    var prompt by remember { mutableStateOf("") }
    val isLocalActiveInChat = state.selectedEngine == AiEngine.LOCAL_LLM

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── Header ─────────────────────────────────────────────────
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Memory, contentDescription = null, tint = AriSoftGreen, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Motor AI local — GGUF", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Inferență text GGUF; istoricul recent al conversației",
                    color = AriSoftTextSecondary,
                    fontSize = 11.sp
                )
            }
            if (tps > 0f) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AriSoftGreen.copy(alpha = 0.2f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("${"%.1f".format(tps)} tok/s", color = AriSoftGreen, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // ── Card de Sinergie cu Chat-ul Principal ──────────────────
        Surface(
            color = if (isLocalActiveInChat) AriSoftGreen.copy(alpha = 0.14f) else AriSoftSurface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (isLocalActiveInChat) AriSoftGreen else AriSoftBorder,
                    RoundedCornerShape(12.dp)
                )
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isLocalActiveInChat) Icons.Default.Verified else Icons.Default.Sync,
                    contentDescription = null,
                    tint = if (isLocalActiveInChat) AriSoftGreen else AriSoftCyan,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLocalActiveInChat) "Activ în Chat: Local LLM" else "Motor curent în Chat: ${state.selectedEngine.badge}",
                        color = AriSoftTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (isLocalActiveInChat)
                            "Orice întrebare pusă în ecranul Chat este răspunsă de acest model local!"
                        else
                            "Apasă butonul alăturat pentru a folosi modelul local direct în Chat.",
                        color = AriSoftTextSecondary,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        onIntent(AriSoftIntent.LoadOfflineModel(currentModel))
                        onIntent(AriSoftIntent.SwitchTab(AriSoftTab.CHAT))
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLocalActiveInChat) AriSoftGreen else AriSoftBlue
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("use_local_llm_in_chat_button")
                ) {
                    Text(
                        text = if (isLocalActiveInChat) "Mergi la Chat" else "Folosește în Chat",
                        color = if (isLocalActiveInChat) Color.Black else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ── Model Selector ─────────────────────────────────────────
        Text("Selectează arhitectura modelului local:", color = AriSoftTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Importă GGUF din telefon") }
        if (importStatus.isNotBlank()) Text(importStatus)
        catalog.forEach { m ->
            val selected = m.id == currentModel
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) AriSoftBlue.copy(alpha = 0.18f) else AriSoftSurface)
                    .border(1.dp, if (selected) AriSoftBlue else AriSoftBorder, RoundedCornerShape(12.dp))
                    .clickable {
                        onIntent(AriSoftIntent.SelectOfflineModel(m.id))
                    }
                    .padding(10.dp)
                    .testTag("offline_model_${m.id}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = selected,
                    onClick = { onIntent(AriSoftIntent.SelectOfflineModel(m.id)) }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(m.displayName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(m.description, color = AriSoftTextSecondary, fontSize = 11.sp)
                }
                val bytes = installedSizes?.get(m.id)
                Text(when {
                    selected && isLoaded -> "Încărcat"
                    bytes != null -> "Instalat · ${"%.1f".format(bytes / 1048576.0)} MiB"
                    installedSizes == null -> "Verificare…"
                    else -> "Neinstalat / neverificat"
                }, color = AriSoftCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { importScope.launch {
                try { engine.unloadModel() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { importStatus = e.message ?: "Eliberare eșuată" }
            } }) { Text("Eliberează RAM") }
            OutlinedButton(onClick = { deleteId = currentModel }) { Text("Șterge model") }
        }
        deleteId?.let { id ->
            AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Ștergi modelul?") },
                text = { Text("Fișierul local și descărcările parțiale vor fi eliminate.") },
                confirmButton = { TextButton(onClick = {
                    deleteId = null
                    importScope.launch {
                        try { engine.deleteModel(id); inventoryRevision++; importStatus = "Model șters" }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { importStatus = e.message ?: "Ștergere eșuată"; inventoryRevision++ }
                    }
                }) { Text("Șterge") } },
                dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Anulează") } })
        }

        // ── Load Model Button + Progress ───────────────────────────
        Button(
            onClick = { onIntent(AriSoftIntent.LoadOfflineModel(currentModel)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("load_offline_model_button"),
            colors = ButtonDefaults.buttonColors(containerColor = if (isLoaded) AriSoftGreen else AriSoftBlue),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(if (isLoaded) Icons.Default.CheckCircle else Icons.Default.Download, contentDescription = null, tint = Color.Black)
            Spacer(Modifier.width(8.dp))
            Text(
                if (isLoaded) "Model Activ în Memorie & Chat (Reîncarcă)" else "Încarcă Modelul & Activează în Chat",
                color = Color.Black,
                fontWeight = FontWeight.Bold
            )
        }

        if (progress.isNotBlank()) {
            Text(
                progress,
                color = AriSoftCyan,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        // ── Offline Chat Box (Sincronizat cu Chat-ul Principal) ────
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Întreabă modelul local (ex: Cât face 25 * 14 + sqrt(144)? / Scrie cod Kotlin)") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("offline_prompt_input"),
            maxLines = 4
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (prompt.isNotBlank() && !state.isOfflineGenerating) {
                        val q = prompt
                        prompt = ""
                        onIntent(AriSoftIntent.AskOfflineModel(q))
                    }
                },
                enabled = prompt.isNotBlank() && !state.isOfflineGenerating,
                modifier = Modifier
                    .weight(1f)
                    .testTag("run_offline_inference_button"),
                colors = ButtonDefaults.buttonColors(containerColor = AriSoftPurple),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (state.isOfflineGenerating) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Procesare locală...")
                } else {
                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Răspunde Aici & Sincronizează în Chat")
                }
            }
        }

        if (state.offlineLastReply.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AriSoftSurface)
                    .border(1.dp, AriSoftGreen.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        state.offlineLastReply,
                        color = AriSoftTextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { onIntent(AriSoftIntent.SwitchTab(AriSoftTab.CHAT)) }) {
                            Icon(Icons.Default.Chat, contentDescription = null, tint = AriSoftCyan, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Vezi conversația în Chat", color = AriSoftCyan, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

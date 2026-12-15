package com.arisoft.companion.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arisoft.companion.*
import kotlinx.coroutines.launch

@Composable
fun CloudModelCatalog(claudeKey: String, mistralKey: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("arisoft_cloud_models", android.content.Context.MODE_PRIVATE) }
    val claude = remember { AnthropicApiService() }
    val mistral = remember { MistralApiService() }
    CatalogSelector("Claude", claudeKey, AnthropicApiService.selectedModelId,
        fetch = { claude.fetchModels().map { list -> list.map { it.id to it.displayName } } },
        select = { prefs.edit().putString("claude", it).apply(); AnthropicApiService.selectedModelId = it })
    CatalogSelector("Mistral", mistralKey, MistralApiService.selectedModelId,
        fetch = { mistral.fetchModels().map { list -> list.filter { it.supportsChat == true }.map { it.id to it.displayName } } },
        select = { prefs.edit().putString("mistral", it).apply(); MistralApiService.selectedModelId = it })
}

@Composable
private fun CatalogSelector(
    provider: String, apiKey: String, initial: String,
    fetch: suspend () -> Result<List<Pair<String, String>>>,
    select: (String) -> Unit
) {
    key(provider, apiKey) {
        val scope = rememberCoroutineScope()
        var models by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
        var selected by remember { mutableStateOf(initial) }
        var loading by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("") }
        var expanded by remember { mutableStateOf(false) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Modele $provider", style = MaterialTheme.typography.titleMedium)
                Text("Selectat: $selected")
                Button(enabled = apiKey.isNotBlank() && !loading, onClick = {
                    loading = true
                    scope.launch {
                        try {
                            fetch().fold(
                                onSuccess = { models = it; status = "${it.size} modele disponibile" },
                                onFailure = { models = emptyList(); status = it.message ?: "Catalog indisponibil" }
                            )
                        } finally { loading = false }
                    }
                }) { Text(if (loading) "Se încarcă..." else "Actualizează catalogul") }
                if (status.isNotBlank()) Text(status)
                Box {
                    OutlinedButton(enabled = models.isNotEmpty(), onClick = { expanded = true }) {
                        Text("Alege modelul")
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        models.forEach { (id, name) ->
                            DropdownMenuItem(text = { Text("$name ($id)") }, onClick = {
                                select(id)
                                selected = id
                                expanded = false
                            })
                        }
                    }
                }
            }
        }
    }
}

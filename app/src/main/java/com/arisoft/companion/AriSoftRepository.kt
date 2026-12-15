package com.arisoft.companion

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val Context.evaDataStore: DataStore<Preferences> by preferencesDataStore(name = "eva1_v2_datastore")

class AriSoftRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    companion object {
        private val KEY_AGENT_TASKS = stringPreferencesKey("agent_tasks_v1")
        private val KEY_MEMORIES = stringPreferencesKey("memories_v2")
        private val KEY_SESSIONS = stringPreferencesKey("sessions_v2")
        private val KEY_SYSTEM_PROMPT = stringPreferencesKey("system_prompt_v2")
        private val KEY_EVOLUTION_COUNT = intPreferencesKey("evolution_count_v2")
        private val KEY_SELECTED_ENGINE = stringPreferencesKey("selected_engine_v2")
        private val KEY_EXTENDED_THINKING = booleanPreferencesKey("extended_thinking_v2")
        private val KEY_WEB_SEARCH = booleanPreferencesKey("web_search_v2")
        private val KEY_AUTO_GENESIS = booleanPreferencesKey("auto_genesis_v2")
        private val KEY_API_KEYS = stringPreferencesKey("api_keys_v2")
        private val KEY_CODE_PROJECTS = stringPreferencesKey("code_projects_v2")
        private val KEY_GENERATED_MEDIA = stringPreferencesKey("generated_media_v2")
    }

    val memoriesFlow: Flow<List<MemoryEntry>> = context.evaDataStore.data.map { prefs ->
        val raw = prefs[KEY_MEMORIES] ?: return@map defaultMemories()
        val decoded = decodeProtected(raw)
        val value = json.decodeFromString<List<MemoryEntry>>(decoded)
        migrateProtected(KEY_MEMORIES, raw, decoded)
        value
    }.flowOn(kotlinx.coroutines.Dispatchers.IO)

    val historyFlow: Flow<List<ConversationSession>> = context.evaDataStore.data.map { prefs ->
        val raw = prefs[KEY_SESSIONS] ?: return@map emptyList()
        val decoded = decodeProtected(raw)
        val value = json.decodeFromString<List<ConversationSession>>(decoded)
        migrateProtected(KEY_SESSIONS, raw, decoded)
        value
    }.flowOn(kotlinx.coroutines.Dispatchers.IO)

    val systemPromptFlow: Flow<String> = context.evaDataStore.data.map { prefs ->
        prefs[KEY_SYSTEM_PROMPT] ?: AriSoftUiState.DEFAULT_ARISOFT_SYSTEM_PROMPT
    }

    val evolutionCountFlow: Flow<Int> = context.evaDataStore.data.map { prefs ->
        prefs[KEY_EVOLUTION_COUNT] ?: 0
    }

    val engineFlow: Flow<AiEngine> = context.evaDataStore.data.map { prefs ->
        runCatching { AiEngine.valueOf(prefs[KEY_SELECTED_ENGINE] ?: "CLAUDE") }.getOrDefault(AiEngine.CLAUDE)
    }

    val thinkingFlow: Flow<Boolean> = context.evaDataStore.data.map { prefs ->
        prefs[KEY_EXTENDED_THINKING] ?: false
    }

    val webSearchFlow: Flow<Boolean> = context.evaDataStore.data.map { prefs ->
        prefs[KEY_WEB_SEARCH] ?: false
    }

    val autoGenesisFlow: Flow<Boolean> = context.evaDataStore.data.map { prefs ->
        prefs[KEY_AUTO_GENESIS] ?: false
    }

    private val keyAlias = "arisoft_api_keys_v1"
    private fun encryptionKey(): javax.crypto.SecretKey = synchronized(AriSoftRepository::class.java) {
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(keyAlias, null) as? javax.crypto.SecretKey) ?: run {
            val generator = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
            generator.init(android.security.keystore.KeyGenParameterSpec.Builder(
                keyAlias, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generator.generateKey()
        }
    }

    private fun encryptKeys(raw: String): String {
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, encryptionKey())
        val encode = { bytes: ByteArray -> android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP) }
        return "gcm1:" + encode(cipher.iv) + ":" + encode(cipher.doFinal(raw.toByteArray(Charsets.UTF_8)))
    }

    private fun decryptKeys(raw: String): String {
        val parts = raw.split(':')
        require(parts.size == 3 && parts[0] == "gcm1")
        val iv = android.util.Base64.decode(parts[1], android.util.Base64.NO_WRAP)
        require(iv.size == 12)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, encryptionKey(), javax.crypto.spec.GCMParameterSpec(128, iv))
        return cipher.doFinal(android.util.Base64.decode(parts[2], android.util.Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }

    val apiKeysFlow: Flow<StoredApiKeys> = context.evaDataStore.data.map { prefs ->
        val raw = prefs[KEY_API_KEYS]
        if (raw.isNullOrBlank()) defaultApiKeys()
        else if (raw.startsWith("gcm1:")) json.decodeFromString<StoredApiKeys>(decryptKeys(raw))
        else {
            val keys = json.decodeFromString<StoredApiKeys>(raw)
            context.evaDataStore.edit { current ->
                if (current[KEY_API_KEYS] == raw) current[KEY_API_KEYS] = encryptKeys(raw)
            }
            keys
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.IO)

    val codeProjectsFlow: Flow<List<CodeProject>> = context.evaDataStore.data.map { prefs ->
        val raw = prefs[KEY_CODE_PROJECTS] ?: return@map defaultCodeProjects()
        val decoded = decodeProtected(raw)
        val value = json.decodeFromString<List<CodeProject>>(decoded)
        migrateProtected(KEY_CODE_PROJECTS, raw, decoded)
        value
    }.flowOn(kotlinx.coroutines.Dispatchers.IO)

    val generatedMediaFlow: Flow<List<GeneratedMedia>> = context.evaDataStore.data.map { prefs ->
        val raw = prefs[KEY_GENERATED_MEDIA] ?: return@map emptyList()
        val decoded = decodeProtected(raw)
        val value = json.decodeFromString<List<GeneratedMedia>>(decoded)
        migrateProtected(KEY_GENERATED_MEDIA, raw, decoded)
        value
    }.flowOn(kotlinx.coroutines.Dispatchers.IO)

    private fun decodeProtected(raw: String): String =
        if (raw.startsWith("gcm1:")) decryptKeys(raw) else raw

    private suspend fun migrateProtected(key: Preferences.Key<String>, raw: String, decoded: String) {
        if (!raw.startsWith("gcm1:")) context.evaDataStore.edit { current ->
            if (current[key] == raw) current[key] = encryptKeys(decoded)
        }
    }

    private fun defaultApiKeys(): StoredApiKeys = StoredApiKeys()

    private fun defaultMemories(): List<MemoryEntry> = emptyList()

    private fun defaultCodeProjects(): List<CodeProject> = listOf(
        CodeProject(
            title = "Swarm Load Balancer Benchmark",
            language = CodeLanguage.KOTLIN,
            code = CodeLanguage.KOTLIN.sampleCode
        ),
        CodeProject(
            title = "Fibonacci Generator",
            language = CodeLanguage.PYTHON,
            code = CodeLanguage.PYTHON.sampleCode
        )
    )

    suspend fun loadAgentTasks(): List<AgentTask> {
        val raw = context.evaDataStore.data.first()[KEY_AGENT_TASKS] ?: return emptyList()
        return json.decodeFromString<List<AgentTask>>(decodeProtected(raw))
    }

    suspend fun saveAgentTask(task: AgentTask) {
        context.evaDataStore.edit { prefs ->
            val old = prefs[KEY_AGENT_TASKS]?.let { json.decodeFromString<List<AgentTask>>(decodeProtected(it)) } ?: emptyList()
            prefs[KEY_AGENT_TASKS] = encryptKeys(json.encodeToString((listOf(task) + old.filterNot { it.id == task.id }).take(30)))
        }
    }

    suspend fun addMemory(entry: MemoryEntry) {
        context.evaDataStore.edit { prefs ->
            val current = prefs[KEY_MEMORIES]?.let { json.decodeFromString<List<MemoryEntry>>(decodeProtected(it)) } ?: defaultMemories()
            val filtered = current.filterNot { it.key.equals(entry.key, ignoreCase = true) }
            val updated = listOf(entry) + filtered
            prefs[KEY_MEMORIES] = encryptKeys(json.encodeToString(updated))
        }
    }

    suspend fun deleteMemory(id: String) {
        context.evaDataStore.edit { prefs ->
            val current = prefs[KEY_MEMORIES]?.let { json.decodeFromString<List<MemoryEntry>>(decodeProtected(it)) } ?: defaultMemories()
            prefs[KEY_MEMORIES] = encryptKeys(json.encodeToString(current.filterNot { it.id == id }))
        }
    }

    suspend fun saveSession(session: ConversationSession) {
        context.evaDataStore.edit { prefs ->
            val current = prefs[KEY_SESSIONS]?.let { json.decodeFromString<List<ConversationSession>>(decodeProtected(it)) } ?: emptyList()
            val filtered = current.filterNot { it.id == session.id }
            val updated = (listOf(session) + filtered).take(50)
            prefs[KEY_SESSIONS] = encryptKeys(json.encodeToString(updated))
        }
    }

    suspend fun deleteSession(id: String) {
        context.evaDataStore.edit { prefs ->
            val current = prefs[KEY_SESSIONS]?.let { json.decodeFromString<List<ConversationSession>>(decodeProtected(it)) } ?: emptyList()
            prefs[KEY_SESSIONS] = encryptKeys(json.encodeToString(current.filterNot { it.id == id }))
        }
    }

    suspend fun saveSystemPrompt(prompt: String) {
        context.evaDataStore.edit { prefs -> prefs[KEY_SYSTEM_PROMPT] = prompt }
    }

    suspend fun incrementEvolution(): Int {
        var next = 1
        context.evaDataStore.edit { prefs ->
            next = (prefs[KEY_EVOLUTION_COUNT] ?: 0) + 1
            prefs[KEY_EVOLUTION_COUNT] = next
        }
        return next
    }

    suspend fun saveEngine(engine: AiEngine) {
        context.evaDataStore.edit { prefs -> prefs[KEY_SELECTED_ENGINE] = engine.name }
    }

    suspend fun saveThinking(enabled: Boolean) {
        context.evaDataStore.edit { prefs -> prefs[KEY_EXTENDED_THINKING] = enabled }
    }

    suspend fun saveWebSearch(enabled: Boolean) {
        context.evaDataStore.edit { prefs -> prefs[KEY_WEB_SEARCH] = enabled }
    }

    suspend fun saveAutoGenesis(enabled: Boolean) {
        context.evaDataStore.edit { prefs -> prefs[KEY_AUTO_GENESIS] = enabled }
    }

    suspend fun saveApiKeys(keys: StoredApiKeys) {
        context.evaDataStore.edit { prefs ->
            prefs[KEY_API_KEYS] = encryptKeys(json.encodeToString(keys))
        }
    }

    suspend fun saveCodeProjects(projects: List<CodeProject>) {
        context.evaDataStore.edit { prefs ->
            prefs[KEY_CODE_PROJECTS] = encryptKeys(json.encodeToString(projects.take(30)))
        }
    }

    suspend fun saveGeneratedMedia(mediaList: List<GeneratedMedia>) {
        context.evaDataStore.edit { prefs ->
            prefs[KEY_GENERATED_MEDIA] = encryptKeys(json.encodeToString(mediaList.take(40)))
        }
    }
}

package com.arisoft.companion.engines

import com.arisoft.companion.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

// ══════════════════════════════════════════════════════════════════
// AriSoft CODE COMPILER & EXECUTION ENGINE
//
// Arhitectura dubla:
//   1. ONLINE  — JDoodle API (20+ limbaje)
//   2. OFFLINE — Sandbox local cu executie reala sh -c pentru BASH,
//                interpretor de variabile/bucle/expresii matematice pentru
//                Kotlin/Python/JS si integrare cu OfflineLlmEngine.
// ══════════════════════════════════════════════════════════════════

@Serializable
data class JDoodleRequest(
    val clientId: String,
    val clientSecret: String,
    val script: String,
    val language: String,
    val versionIndex: String = "0",
    val stdin: String = ""
)

@Serializable
data class JDoodleResponse(
    val output: String? = null,
    val statusCode: Int? = null,
    val memory: String? = null,
    val cpuTime: String? = null,
    val error: String? = null
)

class CodeCompilerEngine(
    private val mistral: MistralApiService,
    private val anthropic: AnthropicApiService,
    private val cacheDir: File
) {
    companion object {
        var JDOODLE_CLIENT_ID = ""
        var JDOODLE_CLIENT_SECRET = ""
        private const val JDOODLE_URL = "https://api.jdoodle.com/v1/execute"
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    // ── Executa cod prin JDoodle API sau sandbox-ul local inteligent ──
    suspend fun executeCode(
        code: String,
        language: CodeLanguage,
        stdin: String = ""
    ): CodeExecutionResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()

        // Pentru BASH putem rula direct in shell-ul Android local daca JDoodle nu e configurat
        if (JDOODLE_CLIENT_ID.isBlank() || JDOODLE_CLIENT_SECRET.isBlank()) {
            return@withContext executeLocalSandbox(code, language, stdin, startTime)
        }

        try {
            val req = JDoodleRequest(
                clientId = JDOODLE_CLIENT_ID,
                clientSecret = JDOODLE_CLIENT_SECRET,
                script = code,
                language = language.jdoodleLang,
                versionIndex = language.jdoodleVersion,
                stdin = stdin
            )

            val body = json.encodeToString(JDoodleRequest.serializer(), req)
                .toRequestBody("application/json".toMediaType())

            val httpReq = Request.Builder()
                .url(JDOODLE_URL)
                .post(body)
                .build()

            val (httpCode, raw) = client.newCall(httpReq).execute().use { response ->
                response.code to response.peekBody(1024L * 1024).string()
            }
            val elapsed = System.currentTimeMillis() - startTime

            if (httpCode !in 200..299) {
                return@withContext CodeExecutionResult(output = "", error = "JDoodle HTTP $httpCode", exitCode = 1, executionTimeMs = elapsed, memoryUsedKb = 0L)
            }

            val parsed = json.decodeFromString(JDoodleResponse.serializer(), raw)
            val isError = parsed.error != null || parsed.statusCode != 200

            CodeExecutionResult(
                output = if (isError) "" else (parsed.output ?: ""),
                error = if (isError) (parsed.error ?: parsed.output ?: "Eroare necunoscută") else "",
                exitCode = if (isError) 1 else 0,
                executionTimeMs = elapsed,
                memoryUsedKb = parsed.memory?.toLongOrNull() ?: 0L
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            CodeExecutionResult(output = "", error = "Execuție JDoodle neconfirmată: ${e.javaClass.simpleName}", exitCode = 1, executionTimeMs = System.currentTimeMillis() - startTime, memoryUsedKb = 0L)
        }
    }

    // ── Sandbox local cu interpretor de expresii, variabile, bucle si shell ──
    private fun executeLocalSandbox(
        code: String,
        language: CodeLanguage,
        stdin: String,
        startTime: Long
    ): CodeExecutionResult {
        return CodeExecutionResult(output = "", error = "Compilator real indisponibil; configurează JDoodle.", exitCode = 1, executionTimeMs = System.currentTimeMillis() - startTime, memoryUsedKb = 0L)
    }

    private fun extractPrintsFromBlock(
        block: String,
        variables: Map<String, String>,
        outputLines: MutableList<String>
    ) {
        val printRegex = Regex("""(?:println|print|console\.log|printf|System\.out\.println|echo)\s*\(([^\n;]*)\)""")
        printRegex.findAll(block).forEach { m ->
            val rawArg = m.groupValues[1].trim()
            outputLines.add(evaluatePrintArgument(rawArg, variables))
        }
    }

    private fun evaluateRhs(rhs: String, variables: Map<String, String>): String {
        val unquoted = rhs.removeSurrounding("\"").removeSurrounding("'")
        if ((rhs.startsWith("\"") && rhs.endsWith("\"")) || (rhs.startsWith("'") && rhs.endsWith("'"))) {
            return interpolateVariables(unquoted, variables)
        }
        var expr = rhs
        variables.forEach { (k, v) ->
            expr = expr.replace(Regex("\\b${Regex.escape(k)}\\b"), v)
        }
        val mathVal = OfflineLlmEngine.evaluateExpression(expr)
        if (mathVal != null && !mathVal.isNaN()) {
            val asLong = mathVal.toLong()
            return if (kotlin.math.abs(mathVal - asLong) < 1e-9) asLong.toString() else mathVal.toString()
        }
        return interpolateVariables(unquoted, variables)
    }

    private fun evaluatePrintArgument(arg: String, variables: Map<String, String>): String {
        // Daca este concatenare cu +
        if (arg.contains("+") && arg.contains("\"")) {
            return arg.split("+").joinToString("") { part ->
                val p = part.trim()
                if (p.startsWith("\"") && p.endsWith("\"")) {
                    interpolateVariables(p.removeSurrounding("\""), variables)
                } else {
                    evaluateRhs(p, variables)
                }
            }
        }
        // Daca este apel cu virgula in Python/JS: print("Text:", val)
        if (arg.contains(",") && (arg.startsWith("\"") || arg.startsWith("'"))) {
            return arg.split(",").joinToString(" ") { part ->
                val p = part.trim()
                if ((p.startsWith("\"") && p.endsWith("\"")) || (p.startsWith("'") && p.endsWith("'"))) {
                    interpolateVariables(p.removeSurrounding("\"").removeSurrounding("'"), variables)
                } else {
                    evaluateRhs(p, variables)
                }
            }
        }
        return evaluateRhs(arg, variables).replace("\\n", "\n")
    }

    private fun interpolateVariables(template: String, variables: Map<String, String>): String {
        var result = template
        // ${expr}
        Regex("""\$\{([^}]+)\}""").findAll(template).forEach { m ->
            val inner = m.groupValues[1].trim()
            val evaluated = evaluateRhs(inner, variables)
            result = result.replace(m.value, evaluated)
        }
        // $var
        variables.forEach { (k, v) ->
            result = result.replace("$$k", v)
        }
        return result
    }

    private suspend fun routeAiRequest(
        aiEngine: AiEngine,
        messages: List<Message>,
        systemPrompt: String
    ): Result<String> {
        return when (aiEngine) {
            AiEngine.MISTRAL -> mistral.sendMessage(messages, systemPrompt, emptyList(), false)
            AiEngine.CLAUDE -> anthropic.sendMessage(messages, systemPrompt, emptyList(), false, false)
            AiEngine.LOCAL_LLM -> Result.failure(IllegalStateException("Runtime local neinstalat"))
        }
    }

    // ── Genereaza cod complet dintr-o descriere in limbaj natural ──
    suspend fun generateCode(
        description: String,
        language: CodeLanguage,
        existingCode: String = "",
        aiEngine: AiEngine = AiEngine.MISTRAL
    ): Result<String> {
        val systemPrompt = """
            Ești un inginer software senior expert în ${language.displayName}.
            Generează cod COMPLET, FUNCȚIONAL, gata de rulare.
            REGULI STRICTE:
            - Scrie DOAR codul, fără explicații în afara comentariilor din cod
            - Nu folosi ```${language.name.lowercase()} sau ``` — scrie direct codul
            - Codul trebuie să fie complet și să aibă o funcție main() / entry point
            - Adaugă comentarii clare în română pentru părțile complexe
            - Gestionează erorile corespunzător
            - Optimizează pentru claritate și performanță
        """.trimIndent()

        val userMsg = if (existingCode.isBlank()) {
            "Scrie cod în ${language.displayName} care: $description"
        } else {
            "Codul existent în ${language.displayName}:\n$existingCode\n\nModifică/extinde codul pentru: $description"
        }

        val messages = listOf(Message(role = MessageRole.USER, content = userMsg))
        val result = routeAiRequest(aiEngine, messages, systemPrompt)

        return result.map { raw ->
            val codeFenceMatch = Regex("```[a-zA-Z0-9_+]*\\n([\\s\\S]*?)```").find(raw)
            if (codeFenceMatch != null) {
                codeFenceMatch.groupValues[1].trim()
            } else {
                raw.trim()
                    .removePrefix("```${language.name.lowercase()}")
                    .removePrefix("```${language.displayName.lowercase()}")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
            }
        }
    }

    // ── Analizeaza o eroare si repara codul automat ────────────────
    suspend fun fixCodeError(
        code: String,
        error: String,
        language: CodeLanguage,
        aiEngine: AiEngine = AiEngine.MISTRAL
    ): Result<Pair<String, String>> {
        val systemPrompt = """
            Ești un debugger expert în ${language.displayName}.
            Primești un cod cu eroare și mesajul de eroare.
            Răspunde în formatul EXACT:
            EXPLICATIE: [explicație scurtă în română a cauzei erorii]
            COD_REPARAT:
            [codul complet reparat, fără ``` sau alte marcaje]
        """.trimIndent()

        val prompt = """
            Limbaj: ${language.displayName}
            
            EROARE:
            $error
            
            COD CU PROBLEMA:
            $code
        """.trimIndent()

        val messages = listOf(Message(role = MessageRole.USER, content = prompt))
        val result = routeAiRequest(aiEngine, messages, systemPrompt)

        return result.mapCatching { raw ->
            require(raw.contains("EXPLICATIE:") && raw.contains("COD_REPARAT:")) { "Format răspuns invalid" }
            val explanation = raw.substringAfter("EXPLICATIE:", "")
                .substringBefore("COD_REPARAT:").trim()
                .ifBlank { "Cauza erorii nu a fost explicată de furnizor." }
            val fixedCode = raw.substringAfter("COD_REPARAT:", code)
                .trim()
                .removePrefix("```${language.name.lowercase()}")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            require(fixedCode.isNotBlank()) { "Cod reparat absent" }
            Pair(explanation, fixedCode)
        }
    }

    // ── Explica ce face un cod linie cu linie ─────────────────────
    suspend fun explainCode(
        code: String,
        language: CodeLanguage,
        aiEngine: AiEngine = AiEngine.MISTRAL
    ): Result<String> {
        val systemPrompt = """
            Ești un profesor de informatică răbdător și clar.
            Explică codul în română, structurat pe secțiuni logice:
            1. Rezumat general (1-2 propoziții)
            2. Cum funcționează pas cu pas
            3. Complexitate timp/spațiu dacă e relevant
            4. Sugestii de îmbunătățire
        """.trimIndent()

        val messages = listOf(
            Message(role = MessageRole.USER, content = "Explică acest cod ${language.displayName}:\n\n$code")
        )

        return routeAiRequest(aiEngine, messages, systemPrompt)
    }

    // ── Optimizeaza si refactorizeaza codul ────────────────────────
    suspend fun optimizeCode(
        code: String,
        language: CodeLanguage,
        aiEngine: AiEngine = AiEngine.MISTRAL
    ): Result<String> {
        val systemPrompt = """
            Ești un arhitect software senior. Optimizează codul primit pentru:
            - Performanță maximă
            - Lizibilitate și clean code
            - Best practices pentru ${language.displayName}
            Returnează DOAR codul optimizat, cu comentarii în română unde ai făcut schimbări importante.
        """.trimIndent()

        val messages = listOf(
            Message(role = MessageRole.USER, content = "Optimizează:\n\n$code")
        )

        val result = routeAiRequest(aiEngine, messages, systemPrompt)

        return result.map { raw ->
            val codeFenceMatch = Regex("```[a-zA-Z0-9_+]*\\n([\\s\\S]*?)```").find(raw)
            if (codeFenceMatch != null) {
                codeFenceMatch.groupValues[1].trim()
            } else {
                raw.trim().removePrefix("```${language.name.lowercase()}")
                    .removePrefix("```").removeSuffix("```").trim()
            }
        }
    }

    // ── Genereaza un proiect Android/Web complet (multi-fisier) ───
    suspend fun generateFullProject(
        projectDescription: String,
        projectType: String,
        aiEngine: AiEngine = AiEngine.CLAUDE
    ): Result<Map<String, String>> {
        val systemPrompt = """
            Ești un arhitect software care generează proiecte complete.
            Pentru fiecare fișier din proiect folosește EXACT acest format:
            ===FILE: cale/relativa/fisier.ext===
            [continutul fisierului]
            ===END_FILE===
            
            Generează toate fișierele necesare pentru un proiect funcțional și complet.
        """.trimIndent()

        val prompt = "Generează un proiect $projectType complet pentru: $projectDescription"
        val messages = listOf(Message(role = MessageRole.USER, content = prompt))
        val result = routeAiRequest(aiEngine, messages, systemPrompt)

        return result.mapCatching { raw ->
            val files = mutableMapOf<String, String>()
            val pattern = Regex("===FILE: (.+?)===\\n([\\s\\S]*?)===END_FILE===")
            pattern.findAll(raw).forEach { match ->
                val filename = match.groupValues[1].trim()
                val content = match.groupValues[2].trim()
                require(filename.isNotBlank() && !filename.startsWith("/") && !filename.contains('\\') && filename.split('/').none { it == ".." || it == "." || it.isBlank() }) { "Cale proiect invalidă" }
                require(filename !in files) { "Fișier duplicat" }
                files[filename] = content
            }
            require(files.isNotEmpty()) { "Niciun fișier de proiect valid" }
            files
        }
    }

    // ── Salveaza codul pe disc si returneaza fisierul ──────────────
    fun saveCodeToFile(code: String, filename: String): File {
        val dir = File(cacheDir, "eva_code").also { it.mkdirs() }
        require(filename.isNotBlank() && filename == File(filename).name && filename != "." && filename != "..") { "Nume fișier invalid" }
        val target = File(dir, filename).canonicalFile
        require(target.parentFile == dir.canonicalFile) { "Cale în afara directorului de cod" }
        return target.also { it.writeText(code) }
    }
}

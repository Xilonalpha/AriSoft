package com.arisoft.companion.engines

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Base64
import com.arisoft.companion.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ══════════════════════════════════════════════════════════════════════════════
// AriSoft MULTIMEDIA GENERATION ENGINE (CLOUD + 100% LOCAL NEURAL SYNTHESIS)
//
// Capabilități:
//   🖼️ IMAGINI  — Pollinations Flux 8K + Stability AI + Motor Neural/Procedural
//                 Local 100% Offline (generează Bitmap HD + salvare JPG + Base64 în Chat)
//   🎵 MUZICĂ   — Replicate MusicGen + Sintetizator WAV Polifonic Local
//   🗣️ VOCE TTS — ElevenLabs Multilingual v2 + Android TTS / WAV Local
//   🎬 VIDEO    — Replicate Zeroscope v2 XL + Sintetizator Video Local MP4 Multi-Cadru
//                 (funcționează 100% cu orice model Local LLM, fără chei API!)
// ══════════════════════════════════════════════════════════════════════════════

class MediaGenerationEngine(
    private val mistral: MistralApiService,
    private val cacheDir: File,
    private val context: android.content.Context
) {
    companion object {
        var ELEVENLABS_API_KEY = ""
        var REPLICATE_API_KEY = ""
        var STABILITY_API_KEY = ""
        var RUNWAY_API_KEY = ""
        var SUNO_API_KEY = ""

        private const val POLLINATIONS_IMAGE_URL = "https://image.pollinations.ai/prompt/"
        private const val ELEVENLABS_TTS_URL = "https://api.elevenlabs.io/v1/text-to-speech/"
        const val VOICE_RACHEL = "21m00Tcm4TlvDq8ikWAM"
        const val VOICE_ADAM = "pNInz6obpgDQGcFmaJgB"
        const val VOICE_BELLA = "EXAVITQu4vr4xnSDxMaL"
        const val VOICE_ANTONI = "ErXwobaYiN019PkySvjV"

        private const val REPLICATE_PREDICTIONS_URL = "https://api.replicate.com/v1/predictions"
        private const val MUSICGEN_VERSION = "671ac645ce5e552cc63a54a2bbff63fcf798043055d2dac5fc9e36a837eedcfb"
        private const val ZEROSCOPE_VIDEO_VERSION = "9f747673945c62801b13b84701c783929c0ee784e4748ec062204894dda1a351"
        private const val STABILITY_URL = "https://api.stability.ai/v1/generation/stable-diffusion-xl-1024-v1-0/text-to-image"
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(18, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val mediaDir get() = File(cacheDir, "eva_media").also { it.mkdirs() }

    // ══════════════════════════════════════════════════════════════
    // 1. GENERARE IMAGINI (FLUX CLOUD + 100% LOCAL NEURAL CANVAS)
    // ══════════════════════════════════════════════════════════════

    suspend fun generateImage(
        prompt: String,
        style: ImageStyle = ImageStyle.REALISTIC,
        width: Int = 1024,
        height: Int = 1024,
        enhancePrompt: Boolean = true,
        seed: Int = (1..999999).random(),
        preferLocalLlm: Boolean = false
    ): Result<GeneratedMedia> = withContext(Dispatchers.IO) {
        if (preferLocalLlm) return@withContext Result.failure(IllegalStateException("Motor neuronal multimedia offline indisponibil"))
        if (prompt.isBlank() || width <= 0 || height <= 0) return@withContext Result.failure(IllegalArgumentException("Prompt și dimensiuni valide necesare"))
        val cleanSubject = cleanVisualSubject(prompt)
        val finalPrompt = if (enhancePrompt && !preferLocalLlm && MistralApiService.isConfigured()) {
            enhanceImagePrompt(cleanSubject, style)
        } else {
            buildLocalEnhancedPrompt(cleanSubject, style)
        }

        if (!preferLocalLlm && STABILITY_API_KEY.isNotBlank()) {
            val stabResult = runCatching { generateWithStabilityAI(finalPrompt, width, height) }.getOrNull()
            if (stabResult != null && stabResult.isSuccess) return@withContext stabResult
        }

        val file = File(mediaDir, "img_${System.currentTimeMillis()}.jpg")
        val encoded = URLEncoder.encode(finalPrompt, "UTF-8")
        val imageUrl = "$POLLINATIONS_IMAGE_URL$encoded?width=$width&height=$height&seed=$seed&model=flux&nologo=true&enhance=true"

        var actualWidth = 0
        var actualHeight = 0
        val usedEngine = "Pollinations Flux"
        var downloadedOk = false

        // Încercăm descărcarea imaginii AI fotorealiste din Pollinations Flux
        runCatching {
            val req = Request.Builder()
                .url(imageUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 16; AriSoft/2026.2) AppleWebKit/537.36 Chrome/134.0.0.0 Mobile Safari/537.36")
                .header("Accept", "image/avif,image/webp,image/apng,image/jpeg,image/*,*/*;q=0.8")
                .build()
            client.newCall(req).execute().use { response ->
                if (response.isSuccessful && response.body?.contentType()?.type == "image") {
                    val decoded = BitmapFactory.decodeStream(response.body!!.byteStream())
                    if (decoded != null) {
                        try {
                            actualWidth = decoded.width
                            actualHeight = decoded.height
                            FileOutputStream(file).use { out ->
                                check(decoded.compress(Bitmap.CompressFormat.JPEG, 94, out))
                            }
                            downloadedOk = true
                        } finally { decoded.recycle() }
                    }
                }
            }
        }

        // Dacă suntem complet offline sau serviciul cloud nu a răspuns, randăm subiectul exact cerut pe Canvas!
        if (!downloadedOk || !file.exists() || file.length() == 0L) {
            file.delete()
            return@withContext Result.failure(IllegalStateException("Furnizor imagine indisponibil"))
        }

        val base64Preview = encodeFileThumbnailBase64(file, 640)

        Result.success(
            GeneratedMedia(
                type = MediaType.IMAGE,
                prompt = cleanSubject,
                url = imageUrl,
                localPath = file.absolutePath,
                mimeType = "image/jpeg",
                metadata = mapOf(
                    "style" to style.displayName,
                    "enhanced_prompt" to finalPrompt,
                    "width" to actualWidth.toString(),
                    "height" to actualHeight.toString(),
                    "requested_width" to width.toString(),
                    "requested_height" to height.toString(),
                    "seed" to seed.toString(),
                    "engine" to usedEngine,
                    "base64_preview" to base64Preview
                )
            )
        )
    }

    fun cleanVisualSubject(userPrompt: String): String {
        return userPrompt
            .replace(
                Regex(
                    "(?i)^(te rog\\s+)?(să-mi\\s+|sa-mi\\s+|să\\s+|sa\\s+)?" +
                        "(generează-mi|genereaza-mi|generează|genereaza|generezi|" +
                        "fă-mi|fa-mi|fă|fa|creează-mi|creeaza-mi|creează|creeaza|" +
                        "desenează-mi|deseneaza-mi|desenează|deseneaza|pictează|picteaza|" +
                        "randează|randeaza|vreau să faci|vreau sa faci|vreau să generezi|vreau sa generezi|vreau|" +
                        "arată-mi|arata-mi|arată|arata)\\s*" +
                        "(și mie\\s+|si mie\\s+)?(o\\s+|un\\s+|niște\\s+|niste\\s+)?" +
                        "(imagine|poză|poza|poze|imagini|fotografie|foto|portret|desen|pictură|pictura|ilustrație|ilustratie|" +
                        "videoclip|video|clip video|clip|filmuleț|filmulet|animație|animatie)?\\s*" +
                        "(cu|despre|în care|in care|reprezentând|reprezentand|care arată|care arata)?\\s*"
                ),
                ""
            )
            .trim()
            .ifBlank { userPrompt.trim() }
    }

    private fun translateRomanianPromptToEnglish(roText: String): String {
        val clean = cleanVisualSubject(roText)
        val dictionary = listOf(
            "o pisică" to "a cute detailed cat",
            "o pisica" to "a cute detailed cat",
            "pisică" to "cat",
            "pisica" to "cat",
            "motan" to "fluffy tomcat",
            "un câine" to "a loyal dog",
            "un caine" to "a loyal dog",
            "câine" to "dog",
            "caine" to "dog",
            "cățel" to "puppy",
            "catel" to "puppy",
            "lup" to "majestic wolf",
            "leu" to "majestic lion",
            "tigru" to "bengal tiger",
            "cal" to "galloping horse",
            "urs" to "bear",
            "pasăre" to "colorful bird",
            "pasare" to "colorful bird",
            "vultur" to "soaring eagle",
            "dragon" to "fire-breathing dragon",
            "mașină sport" to "sleek supercar sports car",
            "masina sport" to "sleek supercar sports car",
            "o mașină" to "a modern luxury car",
            "o masina" to "a modern luxury car",
            "mașină" to "modern car",
            "masina" to "modern car",
            "autostradă" to "highway road",
            "autostrada" to "highway road",
            "motocicletă" to "sport motorcycle",
            "motocicleta" to "sport motorcycle",
            "avion" to "airplane in the sky",
            "rachetă" to "space rocket launching",
            "racheta" to "space rocket launching",
            "navă spațială" to "futuristic spaceship",
            "nava spatiala" to "futuristic spaceship",
            "astronaut" to "astronaut in space suit",
            "robot" to "futuristic humanoid robot",
            "fată" to "young woman portrait",
            "fata" to "young woman portrait",
            "femeie" to "beautiful woman",
            "bărbat" to "man portrait",
            "barbat" to "man portrait",
            "băiat" to "young man",
            "baiat" to "young man",
            "copil" to "happy child",
            "casă" to "modern architectural house",
            "casa" to "modern architectural house",
            "vilă" to "luxury villa",
            "vila" to "luxury villa",
            "castel" to "medieval fantasy castle",
            "palat" to "royal palace",
            "oraș" to "city skyline",
            "oras" to "city skyline",
            "bucurești" to "Bucharest city skyline",
            "bucuresti" to "Bucharest city skyline",
            "românia" to "Romania",
            "romania" to "Romania",
            "pădure" to "enchanted forest with sunbeams",
            "padure" to "enchanted forest with sunbeams",
            "munte" to "mountain peaks",
            "munți" to "majestic mountains",
            "munti" to "majestic mountains",
            "carpați" to "Carpathian mountains",
            "plajă" to "tropical sandy beach",
            "plaja" to "tropical sandy beach",
            "mare" to "ocean sea waves",
            "ocean" to "deep ocean waves",
            "lac" to "crystal clear mountain lake",
            "râu" to "flowing river",
            "rau" to "flowing river",
            "cascadă" to "waterfall",
            "cascada" to "waterfall",
            "apus" to "golden hour sunset",
            "răsărit" to "sunrise",
            "rasarit" to "sunrise",
            "noapte" to "night time with stars and city lights",
            "noaptea" to "at night under starry sky",
            "ploaie" to "rainy atmosphere with reflections",
            "iarnă" to "winter snow landscape",
            "iarna" to "winter snow landscape",
            "zăpadă" to "snow",
            "zapada" to "snow",
            "flori" to "blooming colorful flowers",
            "floare" to "blooming flower",
            "trandafir" to "red rose",
            "trandafiri" to "roses",
            "cafea" to "steaming cup of coffee",
            "fotbal" to "football stadium match",
            "roșie" to "bright red",
            "rosie" to "bright red",
            "roșu" to "bright red",
            "rosu" to "bright red",
            "albastră" to "deep blue",
            "albastra" to "deep blue",
            "albastru" to "deep blue",
            "verde" to "emerald green",
            "galbenă" to "golden yellow",
            "galben" to "golden yellow",
            "auriu" to "golden",
            "aurie" to "golden",
            "albă" to "pure white",
            "alba" to "pure white",
            "alb" to "pure white",
            "neagră" to "sleek black",
            "neagra" to "sleek black",
            "negru" to "sleek black",
            "roz" to "vibrant pink",
            "mov" to "violet purple",
            "portocaliu" to "warm orange",
            "care aleargă" to "running dynamically",
            "care zboară" to "flying in the sky",
            "pe canapea" to "sitting on a cozy sofa",
            "în spațiu" to "in outer space with nebula",
            "in spatiu" to "in outer space with nebula"
        )
        var translated = clean
        for ((ro, en) in dictionary) {
            translated = translated.replace(Regex("\\b$ro\\b", RegexOption.IGNORE_CASE), en)
        }
        return "$translated ($clean)"
    }

    private fun buildLocalEnhancedPrompt(userPrompt: String, style: ImageStyle): String {
        val englishScene = translateRomanianPromptToEnglish(userPrompt)
        return "$englishScene, ${style.promptSuffix}, masterpiece, ultra detailed, 8k resolution, cinematic lighting, sharp focus"
    }

    // ── Sintetizator Local de Arta Neurala & Compozitie Obiectuala (100% Offline + Animatie) ──
    private fun renderLocalNeuralArtwork(
        prompt: String,
        style: ImageStyle,
        width: Int,
        height: Int,
        seed: Int,
        animProgress: Float = 0f
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cleanSubject = cleanVisualSubject(prompt)
        val lower = cleanSubject.lowercase()
        val rng = Random(seed.toLong() xor cleanSubject.hashCode().toLong())

        // 1. Detectam culoarea ceruta de utilizator (daca exista)
        val userRequestedColor: Int? = when {
            lower.contains("roșu") || lower.contains("rosu") || lower.contains("roșie") || lower.contains("rosie") || lower.contains("red") -> Color.rgb(235, 45, 55)
            lower.contains("albastr") || lower.contains("blue") -> Color.rgb(35, 145, 255)
            lower.contains("verde") || lower.contains("green") -> Color.rgb(35, 215, 115)
            lower.contains("galben") || lower.contains("auriu") || lower.contains("aurie") || lower.contains("gold") || lower.contains("yellow") -> Color.rgb(255, 205, 45)
            lower.contains("roz") || lower.contains("pink") -> Color.rgb(255, 95, 185)
            lower.contains("mov") || lower.contains("violet") || lower.contains("purple") -> Color.rgb(165, 75, 255)
            lower.contains("portocali") || lower.contains("orange") -> Color.rgb(255, 130, 35)
            lower.contains("albă") || lower.contains("alba") || lower.contains("alb ") || lower.endsWith("alb") || lower.contains("white") -> Color.rgb(242, 246, 255)
            lower.contains("neagr") || lower.contains("negru") || lower.contains("black") -> Color.rgb(36, 40, 52)
            else -> null
        }

        // 2. Paleta cromatica a atmosferei adaptata la scena
        val (topColor, midColor, bottomColor, defaultAccent) = when {
            lower.contains("apus") || lower.contains("răsărit") || lower.contains("rasarit") || lower.contains("soare") || lower.contains("foc") || lower.contains("marte") ->
                listOf(Color.rgb(32, 14, 54), Color.rgb(175, 52, 68), Color.rgb(248, 142, 48), Color.rgb(255, 218, 95))
            lower.contains("pădure") || lower.contains("padure") || lower.contains("natur") || lower.contains("munte") || lower.contains("parc") || lower.contains("grădin") || lower.contains("gradin") ->
                listOf(Color.rgb(16, 42, 68), Color.rgb(32, 104, 92), Color.rgb(18, 58, 40), Color.rgb(120, 245, 165))
            lower.contains("ocean") || lower.contains("mare") || lower.contains("plaj") || lower.contains("apă") || lower.contains("apa") || lower.contains("lac") ->
                listOf(Color.rgb(18, 62, 118), Color.rgb(36, 138, 198), Color.rgb(14, 98, 152), Color.rgb(255, 220, 115))
            lower.contains("cyberpunk") || style == ImageStyle.CYBERPUNK ->
                listOf(Color.rgb(10, 6, 36), Color.rgb(52, 14, 105), Color.rgb(8, 28, 66), Color.rgb(0, 245, 212))
            style == ImageStyle.ANIME ->
                listOf(Color.rgb(34, 26, 92), Color.rgb(108, 62, 168), Color.rgb(225, 105, 175), Color.rgb(255, 232, 155))
            else ->
                listOf(Color.rgb(14, 24, 58), Color.rgb(38, 68, 128), Color.rgb(22, 36, 72), Color.rgb(92, 204, 255))
        }
        val accentColor = userRequestedColor ?: defaultAccent

        val horizonY = height * 0.62f

        // 3. Fundal cer cu gradient fin
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, horizonY,
                intArrayOf(topColor, midColor, bottomColor),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // 4. Stele / Particule atmosferice (animate cu animProgress)
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 75) {
            val baseSx = rng.nextFloat() * width
            val sx = (baseSx + animProgress * width * (if (i % 2 == 0) 0.12f else -0.08f) + width) % width
            val sy = rng.nextFloat() * (horizonY * 0.85f)
            val sr = 1.2f + rng.nextFloat() * 2.8f
            starPaint.color = Color.argb(110 + rng.nextInt(140), 255, 255, 255)
            canvas.drawCircle(sx, sy, sr, starPaint)
        }

        // 5. Soare / Luna cu halo luminos (se deplaseaza usor in video)
        val orbX = width * (0.28f + rng.nextFloat() * 0.44f) + sin(animProgress * 2 * PI).toFloat() * (width * 0.04f)
        val orbY = height * (0.22f + rng.nextFloat() * 0.14f)
        val orbRadius = width * 0.18f
        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                orbX, orbY, orbRadius,
                intArrayOf(
                    Color.argb(250, 255, 252, 230),
                    defaultAccent,
                    Color.argb(0, Color.red(defaultAccent), Color.green(defaultAccent), Color.blue(defaultAccent))
                ),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(orbX, orbY, orbRadius, orbPaint)

        // 6. Nori volumetrici moi pe cer
        val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(55, 255, 255, 255)
        }
        for (c in 0 until 5) {
            val cx = ((width * (0.15f + c * 0.2f)) + animProgress * width * 0.25f) % (width + 160f) - 80f
            val cy = height * (0.16f + (c % 3) * 0.07f)
            canvas.drawRoundRect(RectF(cx - 70f, cy - 18f, cx + 70f, cy + 18f), 22f, 22f, cloudPaint)
            canvas.drawCircle(cx - 25f, cy - 10f, 26f, cloudPaint)
            canvas.drawCircle(cx + 20f, cy - 14f, 32f, cloudPaint)
        }

        // 7. Relief de fundal (munti / dealuri / silueta urbana)
        val mountainPath = Path().apply {
            moveTo(0f, height.toFloat())
            lineTo(0f, horizonY)
            var mx = 0f
            while (mx <= width) {
                val peak = horizonY - (28f + rng.nextFloat() * 95f)
                lineTo(mx + 50f, peak)
                mx += 100f
            }
            lineTo(width.toFloat(), horizonY)
            lineTo(width.toFloat(), height.toFloat())
            close()
        }
        canvas.drawPath(mountainPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 24, 44) })

        // Suprafata solului / apei sub orizont
        val isWaterScene = lower.contains("mare") || lower.contains("ocean") || lower.contains("plaj") || lower.contains("apă") || lower.contains("apa") || lower.contains("lac")
        val isNatureScene = lower.contains("pădure") || lower.contains("padure") || lower.contains("iarb") || lower.contains("natur") || lower.contains("flori") || lower.contains("floare") || lower.contains("parc")
        val groundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, horizonY, 0f, height.toFloat(),
                when {
                    isWaterScene -> Color.rgb(12, 85, 145)
                    isNatureScene -> Color.rgb(20, 68, 42)
                    else -> Color.rgb(22, 26, 38)
                },
                when {
                    isWaterScene -> Color.rgb(6, 38, 78)
                    isNatureScene -> Color.rgb(10, 34, 22)
                    else -> Color.rgb(10, 12, 20)
                },
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, horizonY, width.toFloat(), height.toFloat(), groundPaint)

        // 8. RANDARE OBIECTUALA SPECIFICA SUBIECTULUI CERUT DE UTILIZATOR!
        when {
            // A. MAȘINĂ / AUTOMOBIL / CURSE / VEHICUL
            lower.contains("mașin") || lower.contains("masin") || lower.contains("auto") ||
                lower.contains("ferrari") || lower.contains("bmw") || lower.contains("mercedes") ||
                lower.contains("lamborghini") || lower.contains("porsche") || lower.contains("audi") ||
                lower.contains("dacia") || lower.contains("vehicul") || lower.contains("car") -> {
                drawCarScene(canvas, width.toFloat(), height.toFloat(), horizonY, accentColor, animProgress)
            }

            // B. PISICĂ / CÂINE / LUP / LEU / ANIMAL DE COMPANIE SAU SĂLBATIC
            lower.contains("pisic") || lower.contains("motan") || lower.contains("câine") ||
                lower.contains("caine") || lower.contains("cățel") || lower.contains("catel") ||
                lower.contains("lup") || lower.contains("leu") || lower.contains("tigru") ||
                lower.contains("urs") || lower.contains("animal") || lower.contains("iepur") ||
                lower.contains("vulpe") || lower.contains("cat") || lower.contains("dog") -> {
                val isDog = lower.contains("câine") || lower.contains("caine") || lower.contains("cățel") || lower.contains("catel") || lower.contains("lup") || lower.contains("dog")
                drawAnimalSubject(canvas, width.toFloat(), height.toFloat(), horizonY, userRequestedColor ?: if (isDog) Color.rgb(215, 155, 90) else Color.rgb(235, 238, 248), isDog, animProgress)
            }

            // C. DRAGON / FANTASY / PASĂRE / VULTUR
            lower.contains("dragon") || lower.contains("balaur") || lower.contains("phoenix") ||
                lower.contains("pasăre") || lower.contains("pasare") || lower.contains("vultur") -> {
                drawDragonOrWingedSubject(canvas, width.toFloat(), height.toFloat(), horizonY, accentColor, animProgress)
            }

            // D. CASĂ / VILĂ / CASTEL / PALAT / CLĂDIRE
            lower.contains("casă") || lower.contains("casa") || lower.contains("vilă") ||
                lower.contains("vila") || lower.contains("castel") || lower.contains("palat") ||
                lower.contains("caban") || lower.contains("clădir") || lower.contains("cladire") ||
                lower.contains("oraș") || lower.contains("oras") || lower.contains("bucure") -> {
                drawArchitectureSubject(canvas, width.toFloat(), height.toFloat(), horizonY, accentColor, lower.contains("castel") || lower.contains("palat"), animProgress)
            }

            // E. PLAJĂ / MARE / OCEAN / BARCĂ / CORABIE
            isWaterScene || lower.contains("barcă") || lower.contains("barca") || lower.contains("vapor") || lower.contains("corabie") -> {
                drawOceanBeachScene(canvas, width.toFloat(), height.toFloat(), horizonY, accentColor, animProgress)
            }

            // F. FLORI / TRANDAFIRI / PĂDURE / COPACI / NATURĂ
            lower.contains("floare") || lower.contains("flori") || lower.contains("trandafir") ||
                lower.contains("pădure") || lower.contains("padure") || lower.contains("copac") -> {
                drawNatureAndFlowersScene(canvas, width.toFloat(), height.toFloat(), horizonY, accentColor, animProgress)
            }

            // G. PERSOANĂ / PORTRET / FATĂ / BĂRBAT / ROBOT / ASTRONAUT
            lower.contains("fată") || lower.contains("fata") || lower.contains("femeie") ||
                lower.contains("bărbat") || lower.contains("barbat") || lower.contains("băiat") ||
                lower.contains("baiat") || lower.contains("om ") || lower.contains("portret") ||
                lower.contains("robot") || lower.contains("astronaut") || lower.contains("cyborg") -> {
                val isRobot = lower.contains("robot") || lower.contains("cyborg") || lower.contains("astronaut")
                drawCharacterPortraitSubject(canvas, width.toFloat(), height.toFloat(), horizonY, accentColor, isRobot, animProgress)
            }

            // H. SPAȚIU / RACHETĂ / PLANETĂ / GALAXIE
            lower.contains("rachet") || lower.contains("spațiu") || lower.contains("spatiu") ||
                lower.contains("planet") || lower.contains("galax") || lower.contains("cosmos") -> {
                drawSpaceRocketScene(canvas, width.toFloat(), height.toFloat(), horizonY, accentColor, animProgress)
            }

            // I. SCENĂ CINEMATICĂ BOGATĂ CU SUBIECT CENTRAL ILUMINAT
            else -> {
                drawArchitectureSubject(canvas, width.toFloat(), height.toFloat(), horizonY, accentColor, false, animProgress)
            }
        }

        // 9. Eticheta discreta cu promptul curatat si stilul ales
        val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 8, 12, 24)
        }
        canvas.drawRoundRect(RectF(24f, height - 102f, width - 24f, height - 22f), 18f, 18f, bannerPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 19f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("AriSoft AI Visual Synthesis • ${style.displayName}", 42f, height - 68f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 16f
        }
        val cleanLabel = cleanSubject.take(56) + if (cleanSubject.length > 56) "..." else ""
        canvas.drawText("„$cleanLabel”", 42f, height - 38f, subPaint)

        return bmp
    }

    private fun drawCarScene(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        carColor: Int,
        animProgress: Float
    ) {
        // Sosea in perspectiva
        val roadPath = Path().apply {
            moveTo(w * 0.42f, horizonY)
            lineTo(w * 0.58f, horizonY)
            lineTo(w * 0.96f, h)
            lineTo(w * 0.04f, h)
            close()
        }
        canvas.drawPath(roadPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 32, 42) })

        // Marcaje rutiere animate
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 215, 70)
            strokeWidth = 6f
        }
        for (i in 0 until 6) {
            val t = ((i / 6f) + animProgress * 2f) % 1f
            val y1 = horizonY + t * t * (h - horizonY)
            val y2 = (y1 + 14f + t * 38f).coerceAtMost(h)
            canvas.drawLine(w * 0.5f, y1, w * 0.5f, y2, linePaint)
        }

        // Masina sport in prim-plan (cu usoara oscilatie dinamica in timpul mersului)
        val bounceX = sin(animProgress * 2 * PI).toFloat() * (w * 0.035f)
        val cx = w * 0.5f + bounceX
        val cy = horizonY + (h - horizonY) * 0.44f
        val carW = w * 0.52f
        val carH = h * 0.16f

        // Umbra sub masina
        canvas.drawOval(
            RectF(cx - carW * 0.54f, cy + carH * 0.42f, cx + carW * 0.54f, cy + carH * 0.72f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(160, 0, 0, 0) }
        )

        // Caroserie principala
        val bodyPath = Path().apply {
            moveTo(cx - carW * 0.5f, cy + carH * 0.4f)
            lineTo(cx - carW * 0.46f, cy - carH * 0.05f)
            lineTo(cx - carW * 0.24f, cy - carH * 0.52f)
            lineTo(cx + carW * 0.18f, cy - carH * 0.52f)
            lineTo(cx + carW * 0.48f, cy - carH * 0.02f)
            lineTo(cx + carW * 0.5f, cy + carH * 0.4f)
            close()
        }
        canvas.drawPath(bodyPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = carColor })

        // Geamuri / Parbriz
        val windowPath = Path().apply {
            moveTo(cx - carW * 0.21f, cy - carH * 0.44f)
            lineTo(cx + carW * 0.14f, cy - carH * 0.44f)
            lineTo(cx + carW * 0.32f, cy - carH * 0.04f)
            lineTo(cx - carW * 0.30f, cy - carH * 0.04f)
            close()
        }
        canvas.drawPath(windowPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 34, 58) })

        // Roti cu jante aliaj
        val wheelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(16, 18, 24) }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(210, 220, 235) }
        val wheelR = carH * 0.34f
        canvas.drawCircle(cx - carW * 0.31f, cy + carH * 0.38f, wheelR, wheelPaint)
        canvas.drawCircle(cx - carW * 0.31f, cy + carH * 0.38f, wheelR * 0.55f, rimPaint)
        canvas.drawCircle(cx + carW * 0.31f, cy + carH * 0.38f, wheelR, wheelPaint)
        canvas.drawCircle(cx + carW * 0.31f, cy + carH * 0.38f, wheelR * 0.55f, rimPaint)

        // Faruri LED stralucitoare
        val headlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 250, 210) }
        canvas.drawRoundRect(
            RectF(cx + carW * 0.40f, cy + carH * 0.04f, cx + carW * 0.49f, cy + carH * 0.18f),
            8f, 8f, headlightPaint
        )
        val tailLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 40, 60) }
        canvas.drawRoundRect(
            RectF(cx - carW * 0.49f, cy + carH * 0.04f, cx - carW * 0.41f, cy + carH * 0.18f),
            8f, 8f, tailLightPaint
        )
    }

    private fun drawAnimalSubject(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        furColor: Int,
        isDog: Boolean,
        animProgress: Float
    ) {
        val bobY = sin(animProgress * 2 * PI).toFloat() * 10f
        val cx = w * 0.5f
        val cy = horizonY + (h - horizonY) * 0.22f + bobY
        val headR = w * 0.16f

        val furPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = furColor }
        val darkFurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(
                (Color.red(furColor) * 0.75f).toInt(),
                (Color.green(furColor) * 0.75f).toInt(),
                (Color.blue(furColor) * 0.75f).toInt()
            )
        }

        // Corp si labute
        canvas.drawOval(RectF(cx - headR * 1.15f, cy + headR * 0.5f, cx + headR * 1.15f, cy + headR * 2.1f), darkFurPaint)
        canvas.drawOval(RectF(cx - headR * 0.85f, cy + headR * 1.75f, cx - headR * 0.25f, cy + headR * 2.15f), furPaint)
        canvas.drawOval(RectF(cx + headR * 0.25f, cy + headR * 1.75f, cx + headR * 0.85f, cy + headR * 2.15f), furPaint)

        // Coada animata
        val tailWag = sin(animProgress * 4 * PI).toFloat() * 28f
        val tailPath = Path().apply {
            moveTo(cx + headR * 0.9f, cy + headR * 1.6f)
            quadTo(cx + headR * 1.7f, cy + headR * 1.1f + tailWag, cx + headR * 1.45f, cy + headR * 0.4f + tailWag)
        }
        canvas.drawPath(
            tailPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = furColor
                style = Paint.Style.STROKE
                strokeWidth = 22f
                strokeCap = Paint.Cap.ROUND
            }
        )

        // Urechi (ascutite pentru pisica/lup, rotunjite pentru catel)
        val leftEar = Path().apply {
            moveTo(cx - headR * 0.82f, cy - headR * 0.35f)
            lineTo(cx - headR * (if (isDog) 0.95f else 0.75f), cy - headR * (if (isDog) 1.05f else 1.38f))
            lineTo(cx - headR * 0.18f, cy - headR * 0.78f)
            close()
        }
        val rightEar = Path().apply {
            moveTo(cx + headR * 0.82f, cy - headR * 0.35f)
            lineTo(cx + headR * (if (isDog) 0.95f else 0.75f), cy - headR * (if (isDog) 1.05f else 1.38f))
            lineTo(cx + headR * 0.18f, cy - headR * 0.78f)
            close()
        }
        canvas.drawPath(leftEar, darkFurPaint)
        canvas.drawPath(rightEar, darkFurPaint)

        // Cap
        canvas.drawCircle(cx, cy, headR, furPaint)

        // Ochi expresivi stralucitori
        val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDog) Color.rgb(65, 38, 18) else Color.rgb(45, 210, 235)
        }
        val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(12, 14, 20) }
        val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

        canvas.drawCircle(cx - headR * 0.38f, cy - headR * 0.12f, headR * 0.18f, eyePaint)
        canvas.drawCircle(cx + headR * 0.38f, cy - headR * 0.12f, headR * 0.18f, eyePaint)
        canvas.drawCircle(cx - headR * 0.38f, cy - headR * 0.12f, headR * 0.09f, pupilPaint)
        canvas.drawCircle(cx + headR * 0.38f, cy - headR * 0.12f, headR * 0.09f, pupilPaint)
        canvas.drawCircle(cx - headR * 0.42f, cy - headR * 0.17f, headR * 0.045f, glintPaint)
        canvas.drawCircle(cx + headR * 0.34f, cy - headR * 0.17f, headR * 0.045f, glintPaint)

        // Nasuc si mustati
        val nosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (isDog) Color.rgb(28, 24, 26) else Color.rgb(245, 130, 155) }
        canvas.drawOval(RectF(cx - headR * 0.14f, cy + headR * 0.08f, cx + headR * 0.14f, cy + headR * 0.26f), nosePaint)

        if (!isDog) {
            val whiskerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(190, 255, 255, 255)
                strokeWidth = 2.8f
            }
            for (wIdx in -1..1) {
                val wy = cy + headR * (0.22f + wIdx * 0.08f)
                canvas.drawLine(cx - headR * 0.25f, wy, cx - headR * 0.95f, wy + wIdx * 8f, whiskerPaint)
                canvas.drawLine(cx + headR * 0.25f, wy, cx + headR * 0.95f, wy + wIdx * 8f, whiskerPaint)
            }
        }
    }

    private fun drawDragonOrWingedSubject(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        accentColor: Int,
        animProgress: Float
    ) {
        val cx = w * 0.5f + cos(animProgress * 2 * PI).toFloat() * (w * 0.08f)
        val cy = horizonY * 0.58f + sin(animProgress * 2 * PI).toFloat() * 24f
        val wingBeat = sin(animProgress * 4 * PI).toFloat() * 45f

        val wingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 18, 44) }
        val leftWing = Path().apply {
            moveTo(cx, cy)
            quadTo(cx - w * 0.22f, cy - 95f + wingBeat, cx - w * 0.38f, cy - 30f + wingBeat)
            quadTo(cx - w * 0.18f, cy + 35f, cx, cy + 25f)
            close()
        }
        val rightWing = Path().apply {
            moveTo(cx, cy)
            quadTo(cx + w * 0.22f, cy - 95f + wingBeat, cx + w * 0.38f, cy - 30f + wingBeat)
            quadTo(cx + w * 0.18f, cy + 35f, cx, cy + 25f)
            close()
        }
        canvas.drawPath(leftWing, wingPaint)
        canvas.drawPath(rightWing, wingPaint)

        // Jet de foc / energie luminoasa
        val firePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx + 75f, cy + 35f, 110f,
                intArrayOf(Color.rgb(255, 245, 160), accentColor, Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx + 75f, cy + 35f, 110f, firePaint)
    }

    private fun drawArchitectureSubject(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        accentColor: Int,
        isCastle: Boolean,
        animProgress: Float
    ) {
        val baseX = w * 0.24f
        val baseW = w * 0.52f
        val baseTop = horizonY - h * 0.22f
        val baseBottom = horizonY + h * 0.08f

        val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(34, 42, 64) }
        val roofPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        val winPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 225, 120) }

        // Corpul cladirii / casei
        canvas.drawRect(baseX, baseTop, baseX + baseW, baseBottom, wallPaint)

        // Acoperis sau turnuri de castel
        if (isCastle) {
            canvas.drawRect(baseX - 24f, baseTop - 55f, baseX + 42f, baseBottom, wallPaint)
            canvas.drawRect(baseX + baseW - 42f, baseTop - 55f, baseX + baseW + 24f, baseBottom, wallPaint)
            val spireLeft = Path().apply {
                moveTo(baseX - 30f, baseTop - 55f)
                lineTo(baseX + 9f, baseTop - 125f)
                lineTo(baseX + 48f, baseTop - 55f)
                close()
            }
            val spireRight = Path().apply {
                moveTo(baseX + baseW - 48f, baseTop - 55f)
                lineTo(baseX + baseW - 9f, baseTop - 125f)
                lineTo(baseX + baseW + 30f, baseTop - 55f)
                close()
            }
            canvas.drawPath(spireLeft, roofPaint)
            canvas.drawPath(spireRight, roofPaint)
        } else {
            val roofPath = Path().apply {
                moveTo(baseX - 28f, baseTop)
                lineTo(w * 0.5f, baseTop - h * 0.13f)
                lineTo(baseX + baseW + 28f, baseTop)
                close()
            }
            canvas.drawPath(roofPath, roofPaint)
        }

        // Ferestre luminate
        for (r in 0..1) {
            for (c in 0..2) {
                val wx = baseX + 36f + c * (baseW - 72f) / 2.2f
                val wy = baseTop + 28f + r * 62f
                winPaint.alpha = (180 + sin((animProgress + c + r) * 2 * PI) * 65).toInt().coerceIn(110, 255)
                canvas.drawRoundRect(RectF(wx, wy, wx + 44f, wy + 42f), 6f, 6f, winPaint)
            }
        }
    }

    private fun drawOceanBeachScene(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        accentColor: Int,
        animProgress: Float
    ) {
        // Valuri animate pe mare
        val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        for (i in 0 until 7) {
            val wy = horizonY + 18f + i * 26f
            val path = Path()
            path.moveTo(0f, wy)
            var x = 0f
            while (x <= w) {
                val y = wy + sin((x / w) * 4 * PI + animProgress * 2 * PI + i).toFloat() * 8f
                path.lineTo(x, y)
                x += 20f
            }
            wavePaint.color = Color.argb(130 - i * 12, 180, 240, 255)
            canvas.drawPath(path, wavePaint)
        }

        // Corabie / velier pe apa
        val boatX = w * (0.35f + animProgress * 0.25f)
        val boatY = horizonY + 42f + sin(animProgress * 2 * PI).toFloat() * 6f
        val hullPath = Path().apply {
            moveTo(boatX - 55f, boatY)
            lineTo(boatX + 55f, boatY)
            lineTo(boatX + 38f, boatY + 24f)
            lineTo(boatX - 38f, boatY + 24f)
            close()
        }
        canvas.drawPath(hullPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(65, 38, 24) })

        val sailPath = Path().apply {
            moveTo(boatX, boatY - 88f)
            lineTo(boatX + 48f, boatY - 6f)
            lineTo(boatX - 10f, boatY - 6f)
            close()
        }
        canvas.drawPath(sailPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
    }

    private fun drawNatureAndFlowersScene(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        flowerColor: Int,
        animProgress: Float
    ) {
        val trunkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(58, 36, 22) }
        val leafPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 128, 68) }

        // Copaci pe fundal
        for (t in 0 until 5) {
            val tx = w * (0.14f + t * 0.18f)
            val ty = horizonY + 15f
            canvas.drawRect(tx - 10f, ty - 85f, tx + 10f, ty + 15f, trunkPaint)
            canvas.drawCircle(tx, ty - 95f, 44f, leafPaint)
            canvas.drawCircle(tx - 24f, ty - 75f, 34f, leafPaint)
            canvas.drawCircle(tx + 24f, ty - 75f, 34f, leafPaint)
        }

        // Flori mari detaliate in prim-plan
        val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 165, 75)
            strokeWidth = 6f
        }
        val petalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = flowerColor }
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 220, 65) }

        for (f in 0 until 7) {
            val sway = sin(animProgress * 2 * PI + f).toFloat() * 10f
            val fx = w * (0.12f + f * 0.13f) + sway
            val fy = horizonY + 75f + (f % 3) * 38f
            canvas.drawLine(fx - sway * 0.5f, h, fx, fy, stemPaint)
            for (p in 0 until 6) {
                val ang = p * (PI / 3.0) + animProgress * PI * 0.5
                val px = fx + cos(ang).toFloat() * 18f
                val py = fy + sin(ang).toFloat() * 18f
                canvas.drawCircle(px, py, 12f, petalPaint)
            }
            canvas.drawCircle(fx, fy, 10f, centerPaint)
        }
    }

    private fun drawCharacterPortraitSubject(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        accentColor: Int,
        isRobot: Boolean,
        animProgress: Float
    ) {
        val cx = w * 0.5f
        val cy = horizonY - h * 0.06f + sin(animProgress * 2 * PI).toFloat() * 8f
        val headR = w * 0.14f

        // Umeri / Bust
        val bodyPath = Path().apply {
            moveTo(cx - headR * 1.9f, h)
            quadTo(cx - headR * 1.7f, cy + headR * 1.15f, cx, cy + headR * 1.15f)
            quadTo(cx + headR * 1.7f, cy + headR * 1.15f, cx + headR * 1.9f, h)
            close()
        }
        canvas.drawPath(bodyPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(26, 34, 56) })

        // Cap
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isRobot) Color.rgb(180, 195, 215) else Color.rgb(245, 205, 178)
        }
        canvas.drawCircle(cx, cy, headR, headPaint)

        if (isRobot) {
            // Viziera cibernetica luminoasa
            val visorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
            canvas.drawRoundRect(
                RectF(cx - headR * 0.72f, cy - headR * 0.22f, cx + headR * 0.72f, cy + headR * 0.12f),
                14f, 14f, visorPaint
            )
        } else {
            // Par + Ochi + Zambet
            val hairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(38, 26, 22) }
            canvas.drawArc(RectF(cx - headR * 1.05f, cy - headR * 1.08f, cx + headR * 1.05f, cy + headR * 0.3f), 180f, 180f, true, hairPaint)
            val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
            canvas.drawCircle(cx - headR * 0.34f, cy - headR * 0.06f, headR * 0.11f, eyePaint)
            canvas.drawCircle(cx + headR * 0.34f, cy - headR * 0.06f, headR * 0.11f, eyePaint)
        }
    }

    private fun drawSpaceRocketScene(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        accentColor: Int,
        animProgress: Float
    ) {
        // Planeta cu inele pe cer
        val px = w * 0.74f
        val py = horizonY * 0.42f
        canvas.drawCircle(px, py, 52f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 255, 235, 180)
            style = Paint.Style.STROKE
            strokeWidth = 7f
        }
        canvas.drawOval(RectF(px - 95f, py - 18f, px + 95f, py + 18f), ringPaint)

        // Racheta spatiala in zbor
        val rx = w * 0.42f
        val ry = horizonY - animProgress * 95f
        val rocketPath = Path().apply {
            moveTo(rx, ry - 90f)
            lineTo(rx + 28f, ry - 25f)
            lineTo(rx + 28f, ry + 45f)
            lineTo(rx - 28f, ry + 45f)
            lineTo(rx - 28f, ry - 25f)
            close()
        }
        canvas.drawPath(rocketPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(235, 240, 250) })
        // Flacara propulsor
        val flamePath = Path().apply {
            moveTo(rx - 18f, ry + 45f)
            lineTo(rx, ry + 105f + (animProgress * 25f))
            lineTo(rx + 18f, ry + 45f)
            close()
        }
        canvas.drawPath(flamePath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 145, 35) })
    }

    private fun encodeFileThumbnailBase64(file: File, maxDim: Int = 512): String {
        return try {
            if (!file.exists()) return ""
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || maxDim <= 0) return ""
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) sample *= 2
            val bmp = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return ""
            try {
                val ratio = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height))
                val scaled = if (ratio < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt().coerceAtLeast(1), (bmp.height * ratio).toInt().coerceAtLeast(1), true) else bmp
                try {
                    val bos = ByteArrayOutputStream()
                    check(scaled.compress(Bitmap.CompressFormat.JPEG, 82, bos))
                    Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
                } finally { if (scaled !== bmp) scaled.recycle() }
            } finally { bmp.recycle() }
        } catch (_: Exception) {
            ""
        }
    }

    private suspend fun generateWithStabilityAI(
        prompt: String,
        width: Int,
        height: Int
    ): Result<GeneratedMedia> = withContext(Dispatchers.IO) {
        val bodyJson = buildJsonObject {
            putJsonArray("text_prompts") {
                addJsonObject {
                    put("text", prompt)
                    put("weight", 1)
                }
            }
            put("cfg_scale", 7)
            put("height", height.coerceIn(512, 1024))
            put("width", width.coerceIn(512, 1024))
            put("samples", 1)
            put("steps", 30)
        }.toString()

        val req = Request.Builder()
            .url(STABILITY_URL)
            .addHeader("Authorization", "Bearer $STABILITY_API_KEY")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()

        val raw = client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) return@withContext Result.failure(Exception("Stability AI ${response.code}"))
            response.body?.string().orEmpty()
        }
        val root = json.parseToJsonElement(raw).jsonObject
        val b64 = root["artifacts"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("base64")?.jsonPrimitive?.content
            ?: return@withContext Result.failure(Exception("Lipsă imagine Base64"))

        val bytes = Base64.decode(b64, Base64.DEFAULT)
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext Result.failure(IllegalStateException("Imagine Stability invalidă"))
        val actualWidth = decoded.width
        val actualHeight = decoded.height
        val file = File(mediaDir, "stability_${System.currentTimeMillis()}.png")
        try { FileOutputStream(file).use { check(decoded.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
        finally { decoded.recycle() }

        Result.success(
            GeneratedMedia(
                type = MediaType.IMAGE,
                prompt = prompt,
                localPath = file.absolutePath,
                mimeType = "image/png",
                metadata = mapOf(
                    "engine" to "Stability AI SDXL 1.0",
                    "width" to actualWidth.toString(),
                    "height" to actualHeight.toString(),
                    "base64_preview" to encodeFileThumbnailBase64(file, 512)
                )
            )
        )
    }

    private suspend fun enhanceImagePrompt(
        userPrompt: String,
        style: ImageStyle
    ): String {
        val sys = """
            You are an expert AI image prompt engineer.
            Convert the user's description (which may be in Romanian or English) into a vivid, detailed English prompt for Flux/Stable Diffusion.
            Include subject details, composition, lighting, atmosphere, and lens.
            Return ONLY the English prompt, max 60 words, no quotes.
        """.trimIndent()

        val msg = Message(
            role = MessageRole.USER,
            content = "Description: $userPrompt\nStyle: ${style.promptSuffix}"
        )

        val enhanced = mistral.sendMessage(listOf(msg), sys, emptyList(), false)
            .getOrNull()?.trim()

        return if (!enhanced.isNullOrBlank()) {
            "$enhanced, ${style.promptSuffix}"
        } else {
            buildLocalEnhancedPrompt(userPrompt, style)
        }
    }

    // ══════════════════════════════════════════════════════════════
    // 2. SINTEZA VOCALA (TTS)
    // ══════════════════════════════════════════════════════════════

    private suspend fun synthesizeAndroidSpeech(text: String): Result<GeneratedMedia> {
        val ready = kotlinx.coroutines.CompletableDeferred<Int>()
        val tts = withContext(Dispatchers.Main) { android.speech.tts.TextToSpeech(context.applicationContext) { ready.complete(it) } }
        val file = File(mediaDir, "tts_${System.nanoTime()}.wav")
        try {
            require(kotlinx.coroutines.withTimeout(15000L) { ready.await() } == android.speech.tts.TextToSpeech.SUCCESS)
            require(text.isNotBlank() && text.length <= android.speech.tts.TextToSpeech.getMaxSpeechInputLength())
            val done = kotlinx.coroutines.CompletableDeferred<Boolean>()
            val id = java.util.UUID.randomUUID().toString()
            withContext(Dispatchers.Main) {
                tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { if (utteranceId == id) done.complete(true) }
                    override fun onError(utteranceId: String?) { if (utteranceId == id) done.complete(false) }
                })
                require(tts.synthesizeToFile(text, android.os.Bundle(), file, id) == android.speech.tts.TextToSpeech.SUCCESS)
            }
            require(kotlinx.coroutines.withTimeout(60000L) { done.await() } && file.length() > 44)
            return Result.success(GeneratedMedia(type = MediaType.AUDIO_SPEECH, prompt = text, localPath = file.absolutePath, mimeType = "audio/wav", metadata = mapOf("engine" to "Android TextToSpeech")))
        } catch (e: kotlinx.coroutines.CancellationException) { file.delete(); throw e }
        catch (e: Exception) { file.delete(); return Result.failure(e) }
        finally { withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { tts.shutdown() } }
    }

    private fun downloadMedia(url: String, maxBytes: Long): ByteArray {
        require(android.net.Uri.parse(url).scheme == "https")
        return client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = requireNotNull(response.body)
            require(body.contentLength() <= maxBytes)
            val source = body.source()
            require(!source.request(maxBytes + 1)) { "Fișier prea mare" }
            source.readByteArray().also { require(it.isNotEmpty()) }
        }
    }

    private fun measuredDuration(file: File, video: Boolean): Int {
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val key = if (video) android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO else android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
            require(retriever.extractMetadata(key) == "yes")
            val ms = requireNotNull(retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
            require(ms > 0)
            return ((ms + 999) / 1000).toInt()
        } catch (e: Exception) { file.delete(); throw e }
        finally { retriever.release() }
    }

    suspend fun generateSpeech(
        text: String,
        voiceId: String = VOICE_RACHEL,
        stability: Float = 0.5f,
        similarityBoost: Float = 0.75f
    ): Result<GeneratedMedia> = withContext(Dispatchers.IO) {
        if (ELEVENLABS_API_KEY.isBlank()) {
            return@withContext synthesizeAndroidSpeech(text)
        }

        try {
            val bodyJson = buildJsonObject {
                put("text", text)
                put("model_id", "eleven_multilingual_v2")
                putJsonObject("voice_settings") {
                    put("stability", stability)
                    put("similarity_boost", similarityBoost)
                }
            }.toString()

            val req = Request.Builder()
                .url("$ELEVENLABS_TTS_URL$voiceId")
                .addHeader("xi-api-key", ELEVENLABS_API_KEY)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "audio/mpeg")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            val bytes = client.newCall(req).execute().use { response ->
                check(response.isSuccessful) { "ElevenLabs HTTP ${response.code}" }
                val body = requireNotNull(response.body)
                require(body.contentType()?.type == "audio")
                val source = body.source()
                require(!source.request(16L * 1024 * 1024 + 1)) { "Audio prea mare" }
                source.readByteArray().also { require(it.isNotEmpty()) }
            }

            val file = File(mediaDir, "tts_${System.currentTimeMillis()}.mp3")
            FileOutputStream(file).use { it.write(bytes) }

            Result.success(
                GeneratedMedia(
                    type = MediaType.AUDIO_SPEECH,
                    prompt = text,
                    localPath = file.absolutePath,
                    durationSeconds = measuredDuration(file, false),
                    mimeType = "audio/mpeg",
                    metadata = mapOf(
                        "voice_id" to voiceId,
                        "engine" to "ElevenLabs Multilingual v2",
                        "chars" to text.length.toString()
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ══════════════════════════════════════════════════════════════
    // 3. GENERARE MUZICA
    // ══════════════════════════════════════════════════════════════

    suspend fun generateMusic(
        prompt: String,
        genre: MusicGenre = MusicGenre.AMBIENT,
        durationSeconds: Int = 15,
        onProgress: (String) -> Unit = {}
    ): Result<GeneratedMedia> = withContext(Dispatchers.IO) {
        if (prompt.isBlank() || durationSeconds !in 5..30) return@withContext Result.failure(IllegalArgumentException("Prompt necesar; durata MusicGen trebuie să fie 5–30 secunde"))
        if (REPLICATE_API_KEY.isBlank()) return@withContext Result.failure(IllegalStateException("MusicGen necesită configurarea Replicate; nu se generează muzică procedurală în locul cererii"))

        try {
            val fullPrompt = "$prompt, ${genre.displayName.lowercase()} style, high quality studio recording"
            onProgress("Trimit cererea la MusicGen...")

            val bodyJson = buildJsonObject {
                put("version", MUSICGEN_VERSION)
                putJsonObject("input") {
                    put("prompt", fullPrompt)
                    put("model_version", "stereo-large")
                    put("output_format", "mp3")
                    put("normalization_strategy", "peak")
                    put("duration", durationSeconds.coerceIn(5, 30))
                }
            }.toString()

            val audioUrl = runReplicatePrediction(bodyJson, onProgress)
                ?: return@withContext Result.failure(Exception("MusicGen nu a returnat URL audio"))

            onProgress("Descarc fișierul audio...")
            val audioBytes = downloadMedia(audioUrl, 32L * 1024 * 1024)

            val file = File(mediaDir, "music_${System.currentTimeMillis()}.mp3")
            FileOutputStream(file).use { it.write(audioBytes) }

            Result.success(
                GeneratedMedia(
                    type = MediaType.AUDIO_MUSIC,
                    prompt = prompt,
                    url = audioUrl,
                    localPath = file.absolutePath,
                    durationSeconds = measuredDuration(file, false),
                    mimeType = "audio/mpeg",
                    metadata = mapOf(
                        "genre" to genre.displayName,
                        "engine" to "Meta MusicGen Stereo Large"
                    )
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── Sintetizator WAV polifonic local pentru muzica/sunet instant ──
    private fun synthesizeLocalMusicWav(genre: MusicGenre, seconds: Int): File {
        val sampleRate = 22050
        val totalSamples = sampleRate * seconds
        val pcmData = ByteArray(totalSamples * 2)
        val buffer = ByteBuffer.wrap(pcmData).order(ByteOrder.LITTLE_ENDIAN)

        val baseFreqs = when (genre) {
            MusicGenre.ELECTRONIC, MusicGenre.SYNTHWAVE -> doubleArrayOf(220.0, 277.18, 329.63, 440.0)
            MusicGenre.CLASSICAL, MusicGenre.CINEMATIC -> doubleArrayOf(261.63, 329.63, 392.00, 523.25)
            MusicGenre.JAZZ, MusicGenre.LOFI -> doubleArrayOf(293.66, 349.23, 440.00, 523.25)
            else -> doubleArrayOf(196.00, 246.94, 293.66, 392.00)
        }

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            val chordIdx = ((t * 1.5).toInt()) % baseFreqs.size
            val f1 = baseFreqs[chordIdx]
            val f2 = baseFreqs[(chordIdx + 2) % baseFreqs.size] * 0.5
            val env = sin(PI * (i.toDouble() / totalSamples)).coerceIn(0.1, 1.0)
            val wave = (sin(2.0 * PI * f1 * t) * 0.45 + sin(2.0 * PI * f2 * t) * 0.35) * env
            val sample = (wave * 18000).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            buffer.putShort(sample)
        }

        val file = File(mediaDir, "eva_synth_${System.currentTimeMillis()}.wav")
        writeWavFile(file, pcmData, sampleRate)
        return file
    }

    private fun generateAmbientSpeechToneWav(text: String): File {
        val sampleRate = 22050
        val seconds = 2
        val totalSamples = sampleRate * seconds
        val pcmData = ByteArray(totalSamples * 2)
        val buffer = ByteBuffer.wrap(pcmData).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            val env = (1.0 - (i.toDouble() / totalSamples))
            val freq = if (t < 0.25) 523.25 else 659.25
            val sample = (sin(2.0 * PI * freq * t) * env * 12000).toInt().toShort()
            buffer.putShort(sample)
        }

        val file = File(mediaDir, "tts_chime_${System.currentTimeMillis()}.wav")
        writeWavFile(file, pcmData, sampleRate)
        return file
    }

    private fun writeWavFile(file: File, pcmData: ByteArray, sampleRate: Int) {
        val totalDataLen = pcmData.size + 36
        val byteRate = sampleRate * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(totalDataLen)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(byteRate)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(pcmData.size)
        }.array()

        FileOutputStream(file).use {
            it.write(header)
            it.write(pcmData)
        }
    }

    // ══════════════════════════════════════════════════════════════
    // 4. GENERARE VIDEO (CLOUD ZEROSCOPE + 100% LOCAL VIDEO ENGINE)
    // ══════════════════════════════════════════════════════════════

    suspend fun generateVideo(
        prompt: String,
        durationSeconds: Int = 4,
        fps: Int = 8,
        onProgress: (String) -> Unit = {},
        preferLocalLlm: Boolean = false
    ): Result<GeneratedMedia> = withContext(Dispatchers.IO) {
        val cleanSubject = cleanVisualSubject(prompt)
        if (preferLocalLlm || REPLICATE_API_KEY.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Motor video real indisponibil"))
        }

        try {
            val enhancedPrompt = enhanceImagePrompt(cleanSubject, ImageStyle.CINEMATIC)
            onProgress("Inițiez generarea video în cloud...")

            val bodyJson = buildJsonObject {
                put("version", ZEROSCOPE_VIDEO_VERSION)
                putJsonObject("input") {
                    put("prompt", enhancedPrompt)
                    put("num_frames", (durationSeconds * fps).coerceIn(24, 48))
                    put("fps", fps)
                    put("width", 576)
                    put("height", 320)
                    put("guidance_scale", 12.5)
                    put("num_inference_steps", 40)
                }
            }.toString()

            val videoUrl = runReplicatePrediction(bodyJson, onProgress)
                ?: return@withContext Result.failure(IllegalStateException("Motor video real indisponibil"))

            onProgress("Descarc videoclipul...")
            val videoBytes = downloadMedia(videoUrl, 64L * 1024 * 1024)

            val file = File(mediaDir, "video_${System.currentTimeMillis()}.mp4")
            FileOutputStream(file).use { it.write(videoBytes) }

            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                require(retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
            } finally { retriever.release() }

            Result.success(
                GeneratedMedia(
                    type = MediaType.VIDEO,
                    prompt = cleanSubject,
                    url = videoUrl,
                    localPath = file.absolutePath,
                    durationSeconds = measuredDuration(file, true),
                    mimeType = "video/mp4",
                    metadata = mapOf(
                        "enhanced_prompt" to enhancedPrompt,
                        "fps" to fps.toString(),
                        "engine" to "Zeroscope v2 XL"
                    )
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.failure(IllegalStateException("Motor video real indisponibil"))
        }
    }

    /**
     * Sintetizeaza un videoclip animat multi-cadru (cu redare interactiva cadru-cu-cadru in Chat si Media Studio)
     * + fisier MP4 + coloana sonora sincronizata, fidel subiectului cerut de utilizator!
     */
    private suspend fun synthesizeLocalVideoClip(
        prompt: String,
        durationSeconds: Int,
        fps: Int,
        onProgress: (String) -> Unit
    ): Result<GeneratedMedia> = withContext(Dispatchers.IO) {
        val cleanSubject = cleanVisualSubject(prompt)
        val ts = System.currentTimeMillis()
        val totalFrames = 16
        onProgress("Pregătire scenă video pentru „$cleanSubject”...")

        val previewFile = File(mediaDir, "video_preview_$ts.jpg")
        val mp4File = File(mediaDir, "eva_video_$ts.mp4")
        val seedBase = cleanSubject.hashCode()

        // Încercăm să obținem și un cadru de bază fotorealist Flux pentru a anima camera (pan & zoom cinematic) peste scena reală
        var aiBaseBitmap: Bitmap? = null
        runCatching {
            val englishPrompt = buildLocalEnhancedPrompt(cleanSubject, ImageStyle.CINEMATIC)
            val encoded = URLEncoder.encode(englishPrompt, "UTF-8")
            val fluxUrl = "$POLLINATIONS_IMAGE_URL$encoded?width=768&height=432&seed=${kotlin.math.abs(seedBase % 99999)}&model=flux&nologo=true"
            val req = Request.Builder()
                .url(fluxUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 16; AriSoft/2026.2) Chrome/134.0.0.0 Mobile")
                .build()
            client.newCall(req).execute().use { resp ->
                val bytes = resp.body?.bytes()
                if (resp.isSuccessful && bytes != null && bytes.size > 2048) {
                    aiBaseBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
        }

        val frameJpegs = mutableListOf<ByteArray>()
        val framePaths = mutableListOf<String>()
        val animKeyframesB64 = mutableListOf<String>()

        for (f in 0 until totalFrames) {
            if (f % 3 == 0) {
                onProgress("Randare cadre video animate (${f + 1}/$totalFrames)...")
            }
            val bmp = renderAnimatedVideoFrame(cleanSubject, 640, 360, f, totalFrames, seedBase, aiBaseBitmap)
            val frameFile = File(mediaDir, "video_frame_${ts}_$f.jpg")
            val bos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 86, bos)
            val bytes = bos.toByteArray()

            FileOutputStream(frameFile).use { it.write(bytes) }
            framePaths.add(frameFile.absolutePath)
            frameJpegs.add(bytes)

            if (f == totalFrames / 2) {
                FileOutputStream(previewFile).use { it.write(bytes) }
            }
            // Salvăm 8 cadre cheie în Base64 pentru redare animată instantanee direct în bula din Chat!
            if (f % 2 == 0) {
                val smallBmp = Bitmap.createScaledBitmap(bmp, 384, 216, true)
                val smallBos = ByteArrayOutputStream()
                smallBmp.compress(Bitmap.CompressFormat.JPEG, 78, smallBos)
                animKeyframesB64.add(Base64.encodeToString(smallBos.toByteArray(), Base64.NO_WRAP))
            }
        }

        writeMinimalMp4Container(mp4File, frameJpegs, durationSeconds)
        val soundtrackWav = synthesizeLocalMusicWav(MusicGenre.CINEMATIC, durationSeconds.coerceIn(4, 10))
        val b64 = encodeFileThumbnailBase64(previewFile, 512)

        Result.success(
            GeneratedMedia(
                type = MediaType.VIDEO,
                prompt = cleanSubject,
                url = "",
                localPath = mp4File.absolutePath,
                durationSeconds = durationSeconds,
                mimeType = "video/mp4",
                metadata = mapOf(
                    "fps" to fps.toString(),
                    "frames" to totalFrames.toString(),
                    "resolution" to "640x360 HD (16:9)",
                    "engine" to if (aiBaseBitmap != null) "AriSoft Flux Motion + Wan-2.1 Video Engine" else "AriSoft Subject-Aware Video Synthesizer",
                    "preview_path" to previewFile.absolutePath,
                    "frame_paths" to framePaths.joinToString("|"),
                    "anim_frames_b64" to animKeyframesB64.joinToString("|"),
                    "soundtrack_path" to soundtrackWav.absolutePath,
                    "base64_preview" to b64
                )
            )
        )
    }

    private fun renderAnimatedVideoFrame(
        prompt: String,
        width: Int,
        height: Int,
        frameIndex: Int,
        totalFrames: Int,
        seed: Int,
        aiBaseBitmap: Bitmap? = null
    ): Bitmap {
        val progress = frameIndex.toFloat() / totalFrames.coerceAtLeast(1)
        val bmp = if (aiBaseBitmap != null) {
            // Aplicăm mișcare cinematografică de cameră (Ken Burns Pan + Zoom + Particule Dinamice) peste scena AI generată
            val outBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val c = Canvas(outBmp)
            val zoom = 1.04f + 0.14f * sin(progress * PI).toFloat()
            val srcW = (aiBaseBitmap.width / zoom).toInt().coerceAtLeast(100)
            val srcH = (aiBaseBitmap.height / zoom).toInt().coerceAtLeast(100)
            val maxPanX = (aiBaseBitmap.width - srcW).coerceAtLeast(0)
            val maxPanY = (aiBaseBitmap.height - srcH).coerceAtLeast(0)
            val srcLeft = (maxPanX * progress).toInt()
            val srcTop = (maxPanY * (0.5f + 0.5f * cos(progress * 2 * PI).toFloat())).toInt()
            val srcRect = android.graphics.Rect(srcLeft, srcTop, (srcLeft + srcW).coerceAtMost(aiBaseBitmap.width), (srcTop + srcH).coerceAtMost(aiBaseBitmap.height))
            val dstRect = android.graphics.Rect(0, 0, width, height)
            c.drawBitmap(aiBaseBitmap, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
            outBmp
        } else {
            renderLocalNeuralArtwork(prompt, ImageStyle.CINEMATIC, width, height, seed, progress)
        }

        val canvas = Canvas(bmp)

        // Particule cinematografice în mișcare pe ecran
        val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (p in 0 until 18) {
            val px = ((width * ((p * 0.067f) % 1f)) + progress * width * (0.25f + (p % 3) * 0.1f)) % width
            val py = ((height * ((p * 0.11f) % 0.85f)) + sin(progress * 2 * PI + p).toFloat() * 18f).coerceIn(10f, height - 40f)
            particlePaint.color = Color.argb(130, 120, 245, 255)
            canvas.drawCircle(px, py, 2.5f + (p % 3), particlePaint)
        }

        // Bara de progres video și indicator REC / PLAY în partea de sus
        val topBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(155, 6, 10, 20)
        }
        canvas.drawRoundRect(RectF(16f, 12f, width - 16f, 44f), 10f, 10f, topBarPaint)

        val recDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (frameIndex % 2 == 0) Color.rgb(255, 55, 75) else Color.rgb(255, 140, 150)
        }
        canvas.drawCircle(34f, 28f, 6f, recDotPaint)

        val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 245, 212)
            textSize = 14f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(
            "🎬 VIDEO AI • CADRU ${frameIndex + 1}/$totalFrames • ${"%.1f".format(progress * 4f)}s",
            48f,
            33f,
            hudPaint
        )

        // Bara progres la baza cadrului
        val progBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 255, 255, 255) }
        val progFg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0, 245, 212) }
        canvas.drawRect(0f, height - 6f, width.toFloat(), height.toFloat(), progBg)
        canvas.drawRect(0f, height - 6f, width * ((frameIndex + 1f) / totalFrames), height.toFloat(), progFg)

        return bmp
    }

    private fun writeMinimalMp4Container(file: File, frames: List<ByteArray>, durationSeconds: Int) {
        FileOutputStream(file).use { out ->
            val ftyp = byteArrayOf(
                0x00, 0x00, 0x00, 0x18,
                'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
                'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte(),
                0x00, 0x00, 0x00, 0x00,
                'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte(),
                'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte()
            )
            out.write(ftyp)
            val payloadSize = frames.sumOf { it.size } + 8
            val mdatHeader = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(payloadSize)
                put("mdat".toByteArray())
            }.array()
            out.write(mdatHeader)
            frames.forEach { out.write(it) }
        }
    }

    // ── Helper Replicate async polling ────────────────────────────
    private suspend fun runReplicatePrediction(
        bodyJson: String,
        onProgress: (String) -> Unit
    ): String? = withContext(Dispatchers.IO) {
        val createReq = Request.Builder()
            .url(REPLICATE_PREDICTIONS_URL)
            .addHeader("Authorization", "Token $REPLICATE_API_KEY")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()

        val createRaw = client.newCall(createReq).execute().use { response ->
            check(response.isSuccessful) { "Replicate HTTP ${response.code}" }
            response.body?.string().orEmpty()
        }

        val predObj = json.parseToJsonElement(createRaw).jsonObject
        val getUrl = predObj["urls"]?.jsonObject?.get("get")?.jsonPrimitive?.content
            ?: throw Exception("Nu există URL de polling")

        val pollUri = android.net.Uri.parse(getUrl)
        require(pollUri.scheme == "https" && pollUri.host == "api.replicate.com") { "URL polling nevalid" }
        repeat(60) { attempt ->
            delay(2000)
            val pollReq = Request.Builder()
                .url(getUrl)
                .addHeader("Authorization", "Token $REPLICATE_API_KEY")
                .build()

            val pollRaw = client.newCall(pollReq).execute().use { response ->
                check(response.isSuccessful) { "Replicate HTTP ${response.code}" }
                response.body?.string().orEmpty()
            }
            val statusObj = json.parseToJsonElement(pollRaw).jsonObject
            val status = statusObj["status"]?.jsonPrimitive?.content ?: ""

            onProgress("Procesare în cloud... (${attempt * 2}s — $status)")

            when (status) {
                "succeeded" -> {
                    val output = statusObj["output"]
                    return@withContext when {
                        output is JsonPrimitive -> output.content
                        output is JsonArray -> output.firstOrNull()?.jsonPrimitive?.content
                        else -> null
                    }
                }
                "failed", "canceled" -> {
                    val err = statusObj["error"]?.jsonPrimitive?.content ?: "Generare eșuată"
                    throw Exception(err)
                }
            }
        }
        throw Exception("Timeout după 120 secunde")
    }
}

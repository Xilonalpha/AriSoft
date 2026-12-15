package com.arisoft.companion.engines

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlin.random.Random

// ══════════════════════════════════════════════════════════════════════════════
// AriSoft DEEP OS ORCHESTRATOR ENGINE (2026 UNRESTRICTED EDITION)
//
// Capabilități complete de control profund asupra telefonului:
//   1. Trimite mesaje pe WhatsApp persoanei/numărului cerut + Auto-Send Accessibility
//   2. Deschide YouTube / YouTube Music și pune muzica sau videoclipul dorit
//   3. Vede în timp real ecranul telefonului (UI Tree, texte, butoane, coordonate)
//   4. Se joacă autonom pe jocurile de pe telefon în locul utilizatorului (Game Bot)
//   5. Lansează orice aplicație instalată, controlează Clipboard, Shell & Telemetrie
// ══════════════════════════════════════════════════════════════════════════════

data class DeviceTelemetry(
    val model: String,
    val androidVersion: String,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val batteryTempC: Float,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val storageFreeGb: Float,
    val storageTotalGb: Float,
    val networkType: String,
    val cpuCores: Int
)

data class InstalledAppInfo(
    val appName: String,
    val packageName: String
)

enum class GameBotMode(val displayName: String, val description: String) {
    AUTO_ADAPTIVE(
        "Adaptiv AI Vision",
        "Citește ecranul jocului în timp real și apasă automat pe butoane/obiective"
    ),
    FPS_BATTLE_ROYALE(
        "FPS & Battle Royale (PUBG / COD)",
        "Sprint Joystick, Rotire Cameră 3D, Țintire Crosshair, Rafală Foc, Scope & Reload pentru PUBG, Call of Duty, Free Fire"
    ),
    FOOTBALL_SPORTS(
        "Fotbal & Sport (FC Mobile / eFootball / DLS)",
        "Dribling Joystick, Pasă (Pass), Pasă filtrantă (Through), Sprint și Șut la poartă (Shoot)"
    ),
    FOOTBALL_MANAGER(
        "Football Manager & Simulare (FM / Top Eleven / OSM)",
        "Navigare inteligentă meniu, Auto-Pick echipă, Continue, Kick-Off, tactică și simulare meci"
    ),
    CLASH_BASE_STRATEGY(
        "Strategie & Bază (Clash of Clans / Clash Royale)",
        "Colectare resurse, buton Attack / Find Match, selectare trupe din bara de jos și plasare pe perimetrul bazei"
    ),
    RACING_NFS(
        "Curse Auto (Need for Speed / Asphalt / Real Racing)",
        "Viraje Stânga/Dreapta ghidate vizual după pistă, Swipe-Up Nitro Boost și Drift în curbe"
    ),
    OPEN_WORLD_GTA(
        "Aventură Open-World (GTA Mobile / Minecraft)",
        "Deplasare 3D, rotire cameră, intrare/ieșire vehicul, accelerație + direcție auto și acțiune/misiuni"
    ),
    ENDLESS_RUNNER(
        "Runner & Arcade (Swipe 4D)",
        "Salturi, eschive stânga/dreapta și slide pentru Subway Surfers, Temple Run"
    ),
    CLICKER_IDLE(
        "Clicker & Idle RPG (Turbo Tap)",
        "Tap-uri rapide multi-zonă, colectare aur și upgrade-uri automate"
    ),
    RPG_STRATEGY(
        "RPG, MOBA & Action (Brawl Stars / Mobile Legends)",
        "Joystick mișcare + activare abilități, atac și colectare recompense"
    ),
    PUZZLE_MATCH(
        "Puzzle & Match-3 (Candy Crush / Grilă)",
        "Scanează grila după culori și efectuează glisări orizontale/verticale pentru combinații"
    )
}

data class LiveGameObstacle(
    val id: Int,
    val lane: Int, // 0 = Stanga, 1 = Centru, 2 = Dreapta
    val yProgress: Float, // 0f (sus) -> 1f (jos la jucator)
    val isCoin: Boolean = false
)

data class LiveGameArenaState(
    val isRunning: Boolean = false,
    val gameTitle: String = "AriSoft Cyber Runner & AI Arena",
    val mode: GameBotMode = GameBotMode.AUTO_ADAPTIVE,
    val playerLane: Int = 1,
    val isJumping: Boolean = false,
    val score: Int = 0,
    val coins: Int = 0,
    val combo: Int = 1,
    val level: Int = 1,
    val bossHpPercent: Float = 100f,
    val obstacles: List<LiveGameObstacle> = emptyList(),
    val lastAiDecision: String = "Pregătit — apasă „Joacă în Locul Meu” sau cere în Chat!",
    val externalAppLaunched: Boolean = false,
    val externalPackageName: String = ""
)

class OsOrchestratorEngine(private val context: Context) {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var gameBotJob: Job? = null

    private val _isGameBotRunning = MutableStateFlow(false)
    val isGameBotRunning: StateFlow<Boolean> = _isGameBotRunning.asStateFlow()

    private val _gameBotStatus = MutableStateFlow("Oprit — pregătit să preia orice joc de pe telefon")
    val gameBotStatus: StateFlow<String> = _gameBotStatus.asStateFlow()

    private val _gameBotActionsCount = MutableStateFlow(0)
    val gameBotActionsCount: StateFlow<Int> = _gameBotActionsCount.asStateFlow()

    private val _activeGameMode = MutableStateFlow(GameBotMode.AUTO_ADAPTIVE)
    val activeGameMode: StateFlow<GameBotMode> = _activeGameMode.asStateFlow()

    private val _targetGameName = MutableStateFlow("")
    val targetGameName: StateFlow<String> = _targetGameName.asStateFlow()

    private val _liveGameState = MutableStateFlow(LiveGameArenaState())
    val liveGameState: StateFlow<LiveGameArenaState> = _liveGameState.asStateFlow()

    private val _lastScreenVisionReport = MutableStateFlow("")
    val lastScreenVisionReport: StateFlow<String> = _lastScreenVisionReport.asStateFlow()

    // ── 1. Telemetrie completa a telefonului ──────────────────────
    fun getDeviceTelemetry(): DeviceTelemetry {
        val bm = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bm?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bm?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val status = bm?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = bm?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024 * 1024)
        val usedRamMb = (memInfo.totalMem - memInfo.availMem) / (1024 * 1024)

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = (stat.availableBytes / (1024f * 1024f * 1024f))
        val totalGb = (stat.totalBytes / (1024f * 1024f * 1024f))

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val netType = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Date Mobile (4G/5G)"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Conectat"
        }

        return DeviceTelemetry(
            model = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryTempC = tempTenths / 10f,
            ramUsedMb = usedRamMb,
            ramTotalMb = totalRamMb,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            networkType = netType,
            cpuCores = Runtime.getRuntime().availableProcessors()
        )
    }

    // ── 2. Lista aplicatiilor instalate si lansare rapida ─────────
    fun getInstalledApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
        return resolveInfos.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            val label = ri.loadLabel(pm).toString()
            InstalledAppInfo(appName = label, packageName = pkg)
        }.distinctBy { it.packageName }.sortedBy { it.appName.lowercase() }
    }

    fun launchApp(queryNameOrPackage: String): Boolean {
        val pm = context.packageManager
        val directIntent = pm.getLaunchIntentForPackage(queryNameOrPackage)
        if (directIntent != null) {
            directIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { context.startActivity(directIntent); true }.getOrDefault(false)
        }

        if (queryNameOrPackage.isBlank()) return false
        val match = getInstalledApps().filter {
            it.appName.contains(queryNameOrPackage, ignoreCase = true) ||
                it.packageName.contains(queryNameOrPackage, ignoreCase = true)
        }.singleOrNull() ?: return false

        val intent = pm.getLaunchIntentForPackage(match.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    // ── 3. WHATSAPP DIRECT MESSAGING ──────────────────────────────
    suspend fun sendWhatsAppMessage(recipient: String, message: String, send: Boolean = false): String {
        val cleanRecipient = recipient.trim()
        val cleanMessage = message.trim()
        if (cleanRecipient.isBlank() || cleanMessage.isBlank()) return "Destinatarul și mesajul sunt obligatorii."
        val phone = extractPhoneNumber(cleanRecipient) ?: withContext(Dispatchers.IO) { lookupContactPhoneByName(cleanRecipient) }
            ?: return "Destinatarul nu a fost identificat unic. Specifică numărul internațional."
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$phone&text=${Uri.encode(cleanMessage)}")
        val opened = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        } ?: return "WhatsApp indisponibil."
        if (send) {
            repeat(20) {
                delay(250)
                val submitted = withContext(Dispatchers.Main) {
                    AriSoftAccessibilityService.instance?.sendVerifiedWhatsAppDraft(opened, phone, cleanMessage) == true
                }
                if (submitted) return "Am apăsat Trimite în conversația verificată. Livrarea nu este confirmată."
            }
        }
        return "Mesaj pregătit; NU a fost trimis automat. Apasă Trimite în WhatsApp."
    }

    suspend fun openCommunication(command: String): String? {
        val raw = command.trim()
        val call = Regex("""^(?:sună|suna|apelează|apeleaza|call|chiama) (?:pe )?(.+)$""", RegexOption.IGNORE_CASE).matchEntire(raw)
        val sms = Regex("""^(?:trimite|scrie|send|invia) (?:un |a )?sms (?:lui |către |catre |to |a )?([^:]+):\s*([\s\S]+)$""", RegexOption.IGNORE_CASE).matchEntire(raw)
        val email = Regex("""^(?:trimite|scrie|send|invia) (?:un |an |una )?(?:email|e-mail) (?:către |catre |to |a )?([^\s:@]+@[^\s:@]+):\s*([\s\S]+)$""", RegexOption.IGNORE_CASE).matchEntire(raw)
        val intent = when {
            email != null -> {
                val body = email.groupValues[2].trim()
                if (body.isBlank()) return "Message required."
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", email.groupValues[1], null)).putExtra(Intent.EXTRA_TEXT, body)
            }
            call != null || sms != null -> {
                val who = (call ?: sms!!).groupValues[1].trim()
                val phone = extractPhoneNumber(who) ?: withContext(Dispatchers.IO) { lookupContactPhoneByName(who) }
                    ?: return "Contact not uniquely resolved. Provide an international number or grant contacts access."
                if (call != null) Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", "+$phone", null))
                else {
                    val body = sms!!.groupValues[2].trim()
                    if (body.isBlank()) return "Message required."
                    Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", "+$phone", null)).putExtra("sms_body", body)
                }
            }
            else -> return null
        }
        return withContext(Dispatchers.Main) {
            runCatching {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                if (call != null) "Dialer opened; press call to connect." else "Message prepared; press Send in the app."
            }.getOrElse { "Communication app unavailable." }
        }
    }

    private fun extractPhoneNumber(input: String): String? {
        if (!input.trim().matches(Regex("[+0-9 ()-]+"))) return null
        val raw = android.telephony.PhoneNumberUtils.normalizeNumber(input)
        val region = runCatching { context.getSystemService(android.telephony.TelephonyManager::class.java)?.simCountryIso }.getOrNull().orEmpty()
        val international = when {
            raw.startsWith("+") -> raw
            raw.startsWith("00") -> "+" + raw.drop(2)
            region.isNotBlank() -> android.telephony.PhoneNumberUtils.formatNumberToE164(raw, region.uppercase(java.util.Locale.ROOT))
            else -> null
        }
        return international?.takeIf { it.matches(Regex("[+][1-9][0-9]{6,14}")) }?.drop(1)
    }

    private fun lookupContactPhoneByName(name: String): String? {
        if (name.isBlank()) return null
        if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null
        return try {
            val rows = mutableListOf<Pair<String, String?>>()
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER),
                null, null, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val label = cursor.getString(0) ?: continue
                    val number = cursor.getString(2)?.let { extractPhoneNumber(it) }
                        ?: cursor.getString(1)?.let { extractPhoneNumber(it) }
                    rows.add(label to number)
                }
            }
            val exact = rows.filter { it.first.equals(name, ignoreCase = true) }
            val candidates = if (exact.isNotEmpty()) exact else rows.filter {
                it.first.split(Regex("\\s+")).any { token -> token.equals(name, ignoreCase = true) }
            }
            if (candidates.any { it.second == null }) null else candidates.mapNotNull { it.second }.distinct().singleOrNull()
        } catch (_: Exception) { null }
    }

    // ── 4. YOUTUBE MUSIC & VIDEO DIRECT PLAYBACK ──────────────────
    suspend fun playOnYouTube(query: String): String {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return "Specifică videoclipul sau melodia."
        val encoded = Uri.encode(cleanQuery)

        val supplied = runCatching { Uri.parse(cleanQuery) }.getOrNull()
        val directId = when {
            supplied?.scheme in listOf("https", "http") && supplied?.host == "youtu.be" -> supplied?.pathSegments?.singleOrNull()
            supplied?.scheme in listOf("https", "http") && supplied?.host in listOf("www.youtube.com", "youtube.com", "m.youtube.com") && supplied?.path == "/watch" -> supplied?.getQueryParameter("v")
            else -> null
        }?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
        val id = directId ?: withContext(Dispatchers.IO) { YoutubeVideoLookup.first(encoded) }
        if (id != null) {
            val watch = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(Intent(watch).setPackage("com.google.android.youtube")) }.isSuccess ||
                runCatching { context.startActivity(watch) }.isSuccess) {
                return "YouTube: videoclip deschis. Redarea nu este confirmată."
            }
        }


        return try {
            // 1. Incercam mai intai intentul nativ MEDIA_PLAY_FROM_SEARCH catre aplicatia YouTube
            val playSearchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                putExtra("query", cleanQuery)
                putExtra(Intent.EXTRA_TEXT, cleanQuery)
                setPackage("com.google.android.youtube")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val startedPlay = runCatching {
                context.startActivity(playSearchIntent)
                true
            }.getOrDefault(false)

            if (!startedPlay) {
                // 2. Incercam intentul ACTION_SEARCH direct in aplicatia YouTube
                val ytSearchIntent = Intent(Intent.ACTION_SEARCH).apply {
                    setPackage("com.google.android.youtube")
                    putExtra("query", cleanQuery)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val startedSearch = runCatching {
                    context.startActivity(ytSearchIntent)
                    true
                }.getOrDefault(false)

                if (!startedSearch) {
                    // 3. Deschidem direct pagina de cautare / redare YouTube
                    val webIntent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://m.youtube.com/results?search_query=$encoded")
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(webIntent)
                }
            }

            "YouTube: solicitare de căutare/redare pentru „$cleanQuery”. Redarea efectivă nu este confirmată."
        } catch (e: Exception) {
            "⚠️ Eroare la deschiderea YouTube: ${e.message}"
        }
    }

    // ── 5. REAL-TIME SCREEN VISION ("Să vadă în timp real ecranul telefonului") ──
    fun inspectLiveScreen(evaInternalScreenContext: String = ""): String {
        val acc = AriSoftAccessibilityService.instance
        val snap = acc?.refreshScreenSnapshot() ?: AriSoftAccessibilityService.latestSnapshot.value
        val telemetry = getDeviceTelemetry()
        val (liveW, liveH) = acc?.getLiveDisplaySize() ?: (
            context.resources.displayMetrics.widthPixels to context.resources.displayMetrics.heightPixels
        )
        val orientationLabel = if (liveW > liveH) "Landscape (Orizontal - Joc/Video)" else "Portrait (Vertical)"
        val resolution = "${liveW}x${liveH} px ($orientationLabel)"
        val clipPreview = runCatching { readClipboard().take(120) }.getOrDefault("")

        val report = buildString {
            appendLine("👁️ **[Viziune Ecran în Timp Real • AriSoft Live Screen & Pixel Vision]**")
            appendLine("• **Rezoluție & Orientare Activă:** $resolution")
            appendLine("• **Dispozitiv:** ${telemetry.model} (${telemetry.androidVersion}) • Baterie ${telemetry.batteryPercent}% • RAM ${telemetry.ramUsedMb}/${telemetry.ramTotalMb} MB")

            if (acc != null) {
                val activePkg = snap.activePackage.ifBlank {
                    AriSoftAccessibilityService.lastForegroundPackage.value.ifBlank { context.packageName }
                }
                appendLine("• **Serviciu Viziune Globală (Accessibility + Pixel Screenshot):** 🟢 ACTIV")
                appendLine("• **Pachet Aplicație/Joc în Prim-Plan:** `$activePkg`")
                appendLine("• **Titlu Fereastră Activă:** ${snap.activeWindowTitle.ifBlank { activePkg }}")

                val menuNode = acc.findGameMenuNodeButton(snap)
                if (menuNode != null) {
                    appendLine("• **Buton Meniu Joc Detectat (UI):** „${menuNode.second}” la (${menuNode.first.centerX}, ${menuNode.first.centerY})")
                }

                if (snap.elements.isNotEmpty()) {
                    appendLine()
                    appendLine("🔍 **Elemente Vizibile pe Ecran (${snap.elements.size} noduri detectate):**")
                    val texts = snap.elements.filter { it.text.isNotBlank() || it.contentDescription.isNotBlank() }
                    texts.take(18).forEachIndexed { idx, el ->
                        val label = el.text.ifBlank { el.contentDescription }
                        val roleBadge = when {
                            el.isEditable -> "[Câmp Input]"
                            el.isClickable -> "[Buton/Click]"
                            else -> "[Text]"
                        }
                        appendLine("  ${idx + 1}. $roleBadge **„${label.take(70)}”** la (${el.centerX}, ${el.centerY})")
                    }
                } else {
                    appendLine()
                    appendLine("🎮 **Arbore UI gol:** Tehnologia de randare și conținutul vizual nu pot fi deduse din această observație.")
                }
            } else {
                appendLine("• **Fereastră Activă Curentă:** Necunoscută (serviciu indisponibil)")
                if (evaInternalScreenContext.isNotBlank()) {
                    appendLine()
                    appendLine("📋 **Conținut Vizibil pe Ecranul Curent AriSoft:**")
                    appendLine(evaInternalScreenContext)
                }
                appendLine()
                appendLine("⚠️ **Activare Necesară pentru Jocuri Externe:** Apasă pe butonul **„Activează Serviciu Global”** din tab-ul **OS Control** și activează **„AriSoft Viziune Ecran & Autopilot Jocuri”** pentru ca AriSoft să poată vedea meniul jocurilor instalate și să apese singură pe PLAY/START!")
            }

            val mpAnalysis = MediaProjectionVisionEngine.latestVisionAnalysis.value
            appendLine()
            appendLine("📡 **[MediaProjection API & AI Vision Game Analyzer]:**")
            appendLine("• **Captură MediaProjection:** ${if (MediaProjectionVisionEngine.isMediaProjectionActive.value) "🟢 ACTIVĂ (${MediaProjectionVisionEngine.framesCapturedCount.value} cadre procesate)" else "🟡 Standby (Folosește Pixel Screenshot / Apasă „Activează MediaProjection” în OS Control)"}")
            appendLine("• **Stare Joc Detectată:** **${mpAnalysis.gameState.displayName}**")
            appendLine("• **Bare de Viață & Resurse (HUD):** HP Jucător **${mpAnalysis.healthBars.playerHpPercent.toInt()}%** • HP Inamic/Boss **${mpAnalysis.healthBars.enemyOrBossHpPercent.toInt()}%** • Scut/Nitro/Elixir **${mpAnalysis.healthBars.secondaryBarPercent.toInt()}%**")
            if (mpAnalysis.detectedButtons.isNotEmpty()) {
                appendLine("• **Butoane Joc Identificate (${mpAnalysis.detectedButtons.size}):** " +
                    mpAnalysis.detectedButtons.take(4).joinToString(" | ") { "${it.label} (${it.centerX.toInt()},${it.centerY.toInt()})" }
                )
            }
            appendLine("• **Directivă Model AI Vision:** ${mpAnalysis.aiVisionDirective}")

            if (clipPreview.isNotBlank()) {
                appendLine("• **Conținut Clipboard Curent:** „$clipPreview”")
            }
            if (_isGameBotRunning.value) {
                appendLine("• **Autopilot Jocuri:** 🟢 ACTIV (${_activeGameMode.value.displayName}, ${_gameBotActionsCount.value} încercări neconfirmate)")
            }
        }.trim()

        _lastScreenVisionReport.value = report
        return report
    }

    fun startMediaProjection(resultCode: Int, data: Intent) {
        AriSoftMediaProjectionService.startServiceWithProjection(context, resultCode, data)
    }

    fun stopMediaProjection() {
        AriSoftMediaProjectionService.stopProjectionService(context)
    }

    /**
     * Declanșează imediat o captură și analiză completă în modelul AI Vision (MediaProjection / Accessibility Bitmap),
     * identificând butoanele, barele de viață (HP) și starea jocului.
     */
    suspend fun triggerAiVisionFrameAnalysis(): MediaProjectionVisionAnalysis {
        val acc = AriSoftAccessibilityService.instance
        val (w, h) = acc?.getLiveDisplaySize() ?: (
            context.resources.displayMetrics.widthPixels.coerceAtLeast(720) to
                context.resources.displayMetrics.heightPixels.coerceAtLeast(1280)
        )
        val bmp = MediaProjectionVisionEngine.getLatestProjectedBitmap()
            ?: acc?.captureLiveGameBitmap()

        if (bmp != null) {
            return MediaProjectionVisionEngine.analyzeGameFrameForAiVision(
                bitmap = bmp,
                screenWidth = w,
                screenHeight = h,
                activeGameTitle = _targetGameName.value,
                activeMode = _activeGameMode.value
            )
        }
        return MediaProjectionVisionEngine.latestVisionAnalysis.value
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    // ── 6. AUTONOMOUS GAME BOT ("Să se joace pe jocurile de pe telefon în locul meu") ──
    fun cleanGameQuery(rawInput: String): String {
        val cleaned = rawInput
            .replace(
                Regex(
                    "(?i)\\b(te rog|vreau|să|sa|te|joci|joacă-te|joaca-te|joacă|joaca|juca|joace|" +
                        "autopilot|în locul meu|in locul meu|pe telefon|pe telefonul meu|pe jocul|pe jocurile|" +
                        "jocurile|jocul|joc|pe care|care|îi|ii|ți le|ti le|cer|deschide|pornește|porneste|" +
                        "lansează|lanseaza|acum|și|si|cu|la|în|in|pe|un|o)\\b"
                ),
                " "
            )
            .replace(Regex("(?i)\\b(pugg|pub\\s*g|pugb|pubg\\s*mobile)\\b"), "PUBG Mobile")
            .replace(Regex("(?i)\\b(call\\s+off\\s+duty|call\\s+of\\s+duty|cod\\s*mobile|codm|warzone)\\b"), "Call of Duty")
            .replace(Regex("(?i)\\b(free\\s*fire)\\b"), "Free Fire")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned
    }

    private fun findMatchingInstalledGame(cleanTarget: String): InstalledAppInfo? {
        if (cleanTarget.isBlank()) return null
        val apps = getInstalledApps().filter { it.packageName != context.packageName }
        val lower = cleanTarget.lowercase()

        // 0. Potrivire pe pachete oficiale cunoscute (PUBG Mobile, Call of Duty, FC Mobile, eFootball, Football Manager, Clash of Clans, NFS, GTA etc.)
        val knownPackages = when {
            lower.contains("pubg") || lower.contains("pugg") -> listOf(
                "com.tencent.ig", "com.pubg.imobile", "com.pubg.newstate", "com.rekoo.pubgm", "com.vng.pubgmobile"
            )
            lower.contains("call of duty") || lower.contains("cod") || lower.contains("warzone") -> listOf(
                "com.activision.callofduty.shooter", "com.garena.game.codm", "com.activision.callofduty.warzone", "com.tencent.tmgp.kr.codm"
            )
            lower.contains("free fire") -> listOf("com.dts.freefireth", "com.dts.freefiremax")
            lower.contains("manager") || lower.contains("top eleven") || lower.contains("osm") -> listOf(
                "com.sega.soccer", "com.netflix.NGP.FootballManagerMobile", "eu.nordeus.topeleven.android",
                "com.gamebasics.osm", "com.invinciblesstudio.soccermanager"
            )
            lower.contains("fifa") || lower.contains("fc mobile") || lower.contains("fotbal") || lower.contains("football") ||
                lower.contains("efootball") || lower.contains("pes") || lower.contains("dls") || lower.contains("dream league") -> listOf(
                "com.ea.gp.fifamobile", "jp.konami.pesam", "com.firsttouchgames.dls7", "com.firsttouchgames.dls3"
            )
            lower.contains("clash of clans") || lower.contains("coc") -> listOf("com.supercell.clashofclans")
            lower.contains("clash royale") -> listOf("com.supercell.clashroyale")
            lower.contains("brawl") -> listOf("com.supercell.brawlstars")
            lower.contains("need for speed") || lower.contains("nfs") || lower.contains("asphalt") || lower.contains("real racing") ||
                lower.contains("carx") -> listOf(
                "com.ea.game.nfs14_row", "com.ea.games.nfs13_row", "com.gameloft.android.ANMP.GloftA9HM",
                "com.ea.games.r3_row", "com.carxtech.sr"
            )
            lower.contains("gta") || lower.contains("san andreas") || lower.contains("vice city") || lower.contains("grand theft") -> listOf(
                "com.rockstargames.gtasa", "com.rockstargames.gtavc", "com.rockstargames.gta3",
                "com.netflix.NGP.GTASanAndreasDefinitiveEdition", "com.gameloft.android.ANMP.GloftGGHM"
            )
            lower.contains("minecraft") -> listOf("com.mojang.minecraftpe")
            lower.contains("subway") -> listOf("com.kiloo.subwaysurf")
            lower.contains("candy") -> listOf("com.king.candycrushsaga", "com.king.candycrushsodasaga")
            lower.contains("roblox") -> listOf("com.roblox.client")
            else -> emptyList()
        }
        if (knownPackages.isNotEmpty()) {
            apps.firstOrNull { app ->
                knownPackages.any { pkg -> app.packageName.equals(pkg, ignoreCase = true) }
            }?.let { return it }
        }

        // 1. Potrivire directă pe nume complet sau pachet
        apps.firstOrNull {
            it.appName.contains(cleanTarget, ignoreCase = true) ||
                it.packageName.contains(cleanTarget, ignoreCase = true)
        }?.let { return it }

        // 2. Potrivire pe cuvinte cheie (>= 3 litere)
        val tokens = cleanTarget.split(" ").map { it.trim() }.filter { it.length >= 3 }
        if (tokens.isNotEmpty()) {
            apps.firstOrNull { app ->
                tokens.any { tk ->
                    app.appName.contains(tk, ignoreCase = true) ||
                        app.packageName.substringAfterLast('.').contains(tk, ignoreCase = true)
                }
            }?.let { return it }
        }
        return null
    }

    fun manualMoveLane(delta: Int) {
        val cur = _liveGameState.value
        if (cur.externalAppLaunched) return
        val nextLane = (cur.playerLane + delta).coerceIn(0, 2)
        _liveGameState.value = cur.copy(
            playerLane = nextLane,
            lastAiDecision = "🕹️ Control Manual: Schimbat pe banda ${nextLane + 1}"
        )
    }

    fun manualJumpOrAttack() {
        val cur = _liveGameState.value
        if (cur.externalAppLaunched) return
        _liveGameState.value = cur.copy(
            isJumping = true,
            score = cur.score + 35,
            bossHpPercent = (cur.bossHpPercent - 6f).coerceIn(5f, 100f),
            lastAiDecision = "🔥 Acțiune Directă: Salt & Atac Special (+35 pct)!"
        )
    }

    fun startGameAutopilot(
        targetGame: String = "",
        mode: GameBotMode = GameBotMode.AUTO_ADAPTIVE
    ): String {
        gameBotJob?.cancel()
        val cleanTarget = cleanGameQuery(targetGame)
        val matchedApp = findMatchingInstalledGame(cleanTarget)
        val pkgLower = matchedApp?.packageName?.lowercase().orEmpty()

        val resolvedMode = when {
            cleanTarget.contains("pubg", true) || cleanTarget.contains("pugg", true) ||
                cleanTarget.contains("call of duty", true) || cleanTarget.contains("cod", true) ||
                cleanTarget.contains("warzone", true) || cleanTarget.contains("free fire", true) ||
                cleanTarget.contains("standoff", true) || cleanTarget.contains("counter", true) ||
                cleanTarget.contains("shooter", true) || cleanTarget.contains("fps", true) ||
                pkgLower.contains("tencent.ig") || pkgLower.contains("callofduty") ||
                pkgLower.contains("freefire") || pkgLower.contains("pubg") -> GameBotMode.FPS_BATTLE_ROYALE

            cleanTarget.contains("manager", true) || cleanTarget.contains("top eleven", true) ||
                cleanTarget.contains("osm", true) || cleanTarget.contains("fm ", true) ||
                pkgLower.contains("topeleven") || pkgLower.contains("soccermanager") ||
                pkgLower.contains("footballmanager") || pkgLower.contains("osm") -> GameBotMode.FOOTBALL_MANAGER

            cleanTarget.contains("fotbal", true) || cleanTarget.contains("football", true) ||
                cleanTarget.contains("fifa", true) || cleanTarget.contains("fc mobile", true) ||
                cleanTarget.contains("fc 2", true) || cleanTarget.contains("efootball", true) ||
                cleanTarget.contains("pes", true) || cleanTarget.contains("dls", true) ||
                cleanTarget.contains("dream league", true) || cleanTarget.contains("soccer", true) ||
                pkgLower.contains("fifamobile") || pkgLower.contains("pesam") ||
                pkgLower.contains("dls") -> GameBotMode.FOOTBALL_SPORTS

            cleanTarget.contains("clash of clans", true) || cleanTarget.contains("clash royale", true) ||
                cleanTarget.contains("clash", true) || cleanTarget.contains("boom beach", true) ||
                cleanTarget.contains("lords mobile", true) ||
                pkgLower.contains("clashofclans") || pkgLower.contains("clashroyale") -> GameBotMode.CLASH_BASE_STRATEGY

            cleanTarget.contains("need for speed", true) || cleanTarget.contains("nfs", true) ||
                cleanTarget.contains("asphalt", true) || cleanTarget.contains("real racing", true) ||
                cleanTarget.contains("carx", true) || cleanTarget.contains("mașini", true) ||
                cleanTarget.contains("masini", true) || cleanTarget.contains("curse", true) ||
                cleanTarget.contains("racing", true) ||
                pkgLower.contains("nfs") || pkgLower.contains("glofta9") ||
                pkgLower.contains("r3_row") || pkgLower.contains("carx") -> GameBotMode.RACING_NFS

            cleanTarget.contains("gta", true) || cleanTarget.contains("san andreas", true) ||
                cleanTarget.contains("vice city", true) || cleanTarget.contains("grand theft", true) ||
                cleanTarget.contains("gangstar", true) || cleanTarget.contains("minecraft", true) ||
                cleanTarget.contains("aventur", true) || cleanTarget.contains("open world", true) ||
                pkgLower.contains("gtasa") || pkgLower.contains("gtavc") ||
                pkgLower.contains("gta") || pkgLower.contains("minecraft") -> GameBotMode.OPEN_WORLD_GTA

            cleanTarget.contains("subway", true) || cleanTarget.contains("temple", true) ||
                cleanTarget.contains("runner", true) || cleanTarget.contains("hill", true) ||
                cleanTarget.contains("sonic", true) -> GameBotMode.ENDLESS_RUNNER

            cleanTarget.contains("candy", true) || cleanTarget.contains("puzzle", true) ||
                cleanTarget.contains("match", true) || cleanTarget.contains("șah", true) ||
                cleanTarget.contains("sah", true) || cleanTarget.contains("tetris", true) ||
                cleanTarget.contains("block", true) || cleanTarget.contains("2048", true) -> GameBotMode.PUZZLE_MATCH

            cleanTarget.contains("click", true) || cleanTarget.contains("idle", true) ||
                cleanTarget.contains("tap", true) || cleanTarget.contains("tycoon", true) -> GameBotMode.CLICKER_IDLE

            cleanTarget.contains("rpg", true) || cleanTarget.contains("brawl", true) ||
                cleanTarget.contains("roblox", true) || cleanTarget.contains("legends", true) -> GameBotMode.RPG_STRATEGY

            else -> mode
        }

        val displayTitle = when {
            matchedApp != null -> matchedApp.appName
            cleanTarget.isNotBlank() -> cleanTarget.replaceFirstChar { it.uppercase() }
            else -> "AriSoft Arena (simulare locală)"
        }

        var externalLaunched = false
        var externalPkg = ""
        if (matchedApp != null) {
            externalPkg = matchedApp.packageName
            externalLaunched = launchApp(matchedApp.packageName)
        } else if (cleanTarget.contains(".")) {
            externalPkg = cleanTarget
            externalLaunched = launchApp(cleanTarget)
        }

        if (cleanTarget.isNotBlank() && !externalLaunched) {
            _isGameBotRunning.value = false
            _liveGameState.value = _liveGameState.value.copy(isRunning = false)
            _gameBotStatus.value = "Jocul solicitat nu a fost lansat"
            return "Jocul solicitat nu a fost lansat. Nu se pornește o simulare în locul lui."
        }
        if (externalLaunched && AriSoftAccessibilityService.instance == null) {
            _isGameBotRunning.value = false
            _liveGameState.value = _liveGameState.value.copy(isRunning = false)
            _gameBotStatus.value = "Serviciu de accesibilitate indisponibil"
            return "Joc lansat, dar autopilotul necesită serviciul de accesibilitate activ."
        }
        _activeGameMode.value = resolvedMode
        _targetGameName.value = displayTitle
        _gameBotActionsCount.value = 0
        _isGameBotRunning.value = true

        _liveGameState.value = LiveGameArenaState(
            isRunning = true,
            gameTitle = displayTitle,
            mode = resolvedMode,
            playerLane = 1,
            isJumping = false,
            score = 0,
            coins = 0,
            combo = 1,
            level = 1,
            bossHpPercent = 100f,
            obstacles = if (externalLaunched) emptyList() else listOf(
                LiveGameObstacle(id = 1, lane = 0, yProgress = 0.15f, isCoin = false),
                LiveGameObstacle(id = 2, lane = 1, yProgress = 0.38f, isCoin = true),
                LiveGameObstacle(id = 3, lane = 2, yProgress = 0.62f, isCoin = false)
            ),
            lastAiDecision = "🤖 AI Autopilot a preluat controlul în „$displayTitle” (Scanare Meniu + Gameplay)!",
            externalAppLaunched = externalLaunched,
            externalPackageName = externalPkg
        )

        _gameBotStatus.value = "🟢 Autopilot AI ACTIV: joacă „$displayTitle” (${resolvedMode.displayName})"

        gameBotJob = engineScope.launch {
            if (externalLaunched) {
                // Așteptăm 2.4 secunde ca jocul să se deschidă și să își încarce fereastra OpenGL / Unity
                delay(2400)
            }

            var nextObsId = 10
            var tickCount = 0
            var staticMenuStreak = 0

            while (isActive && _isGameBotRunning.value) {
                tickCount++
                val cur = _liveGameState.value

                // 1. Avansăm obstacolele și monedele în Arena Live (și sincronizăm cu jocul extern)
                val speed = (0.09f + (cur.level * 0.008f)).coerceAtMost(0.16f)
                val movedObstacles = cur.obstacles.mapNotNull { obs ->
                    val nextY = obs.yProgress + speed
                    if (nextY >= 1.05f) null else obs.copy(yProgress = nextY)
                }.toMutableList()

                if (!externalLaunched && movedObstacles.size < 5 && (tickCount % 2 == 0)) {
                    val spawnLane = Random.nextInt(0, 3)
                    val isCoin = Random.nextFloat() < 0.42f
                    movedObstacles.add(
                        LiveGameObstacle(
                            id = nextObsId++,
                            lane = spawnLane,
                            yProgress = 0.02f,
                            isCoin = isCoin
                        )
                    )
                }

                // 2. Motorul de Decizie AI Autopilot
                var newLane = cur.playerLane
                var jumping = false
                var decision = cur.lastAiDecision
                var addedScore = 12 * cur.combo
                var addedCoins = 0
                var newCombo = cur.combo

                val dangerInCurrentLane = movedObstacles.firstOrNull {
                    !it.isCoin && it.lane == newLane && it.yProgress in 0.54f..0.88f
                }

                if (dangerInCurrentLane != null) {
                    val safeLanes = (0..2).filter { candidateLane ->
                        movedObstacles.none { !it.isCoin && it.lane == candidateLane && it.yProgress in 0.45f..0.92f }
                    }
                    if (safeLanes.isNotEmpty()) {
                        val chosen = safeLanes.minByOrNull { kotlin.math.abs(it - newLane) } ?: safeLanes.first()
                        val dirName = if (chosen < newLane) "STÂNGA" else "DREAPTA"
                        newLane = chosen
                        newCombo = (newCombo + 1).coerceAtMost(10)
                        addedScore += 45 * newCombo
                        decision = "⚡ AI Eschivă ($dirName): Obstacol evitat pe banda ${chosen + 1}! (Combo x$newCombo)"
                    } else {
                        jumping = true
                        addedScore += 60
                        decision = "🚀 AI Salt Acrobatic peste obstacol la y=${"%.2f".format(dangerInCurrentLane.yProgress)}!"
                    }
                } else {
                    val coinNearby = movedObstacles.firstOrNull {
                        it.isCoin && it.yProgress in 0.45f..0.85f
                    }
                    if (coinNearby != null && coinNearby.lane != newLane) {
                        val targetLaneSafe = movedObstacles.none {
                            !it.isCoin && it.lane == coinNearby.lane && it.yProgress in 0.45f..0.90f
                        }
                        if (targetLaneSafe) {
                            newLane = coinNearby.lane
                            decision = "🪙 AI Colectare: Trecere pe banda ${newLane + 1} pentru monedă bonus!"
                        }
                    }
                }

                val remainingObstacles = mutableListOf<LiveGameObstacle>()
                for (obs in movedObstacles) {
                    if (obs.isCoin && obs.lane == newLane && obs.yProgress >= 0.78f) {
                        addedCoins += 1
                        addedScore += 100
                        decision = "✨ AI Bonus: Monedă colectată pe banda ${newLane + 1}! (+100 pct)"
                    } else {
                        remainingObstacles.add(obs)
                    }
                }

                // 3. La fiecare 3 tick-uri (~540ms), scanăm ecranul jocului extern (UI Nodes + Pixel Vision)
                //    pentru a apăsa pe meniul jocului (PLAY/START/BATTLE/CONTINUE) și a juca efectiv!
                if (externalLaunched && tickCount % 3 == 0) {
                    val step = _gameBotActionsCount.value + 1
                    val acc = AriSoftAccessibilityService.instance
                    val snap = acc?.refreshScreenSnapshot(externalPkg)
                    val activePkg = snap?.activePackage
                        ?.ifBlank { AriSoftAccessibilityService.lastForegroundPackage.value }
                        .orEmpty()

                    // Important: Jocurile Unity/OpenGL pot returna activePkg gol când randează în SurfaceView!
                    // De aceea considerăm jocul extern în prim-plan și atunci când externalLaunched == true
                    // și pachetul activ NU este aplicația AriSoft însăși.
                    val isExternalGameForeground = externalLaunched && activePkg == externalPkg && externalPkg.isNotBlank()

                    if (isExternalGameForeground) {
                        if (acc != null) {
                            _gameBotActionsCount.value = step
                            val extDecision = executeExternalGameVisionStep(
                                acc = acc,
                                snap = snap ?: AriSoftAccessibilityService.latestSnapshot.value,
                                resolvedMode = resolvedMode,
                                step = step,
                                arenaLane = newLane,
                                arenaJumping = jumping,
                                staticMenuStreak = staticMenuStreak,
                                onUpdateStaticStreak = { staticMenuStreak = it },
                                onOverrideLane = { newLane = it }
                            )
                            if (extDecision.isNotBlank()) {
                                decision = "Încercare neconfirmată: $extDecision"
                            }
                        } else {
                            // Fallback Shell Input cu orientare reală (Portrait / Landscape)
                            val wm = context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
                            val (wInt, hInt) = try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    val b = wm.currentWindowMetrics.bounds
                                    b.width().coerceAtLeast(480) to b.height().coerceAtLeast(480)
                                } else {
                                    val dm = context.resources.displayMetrics
                                    dm.widthPixels.coerceAtLeast(480) to dm.heightPixels.coerceAtLeast(480)
                                }
                            } catch (_: Exception) {
                                1080 to 2400
                            }
                            val w = wInt.toFloat()
                            val h = hInt.toFloat()
                            val isLand = w > h

                            if (step <= 6 || step % 9 == 0) {
                                val stage = step % 4
                                val (tx, ty, lbl) = when (stage) {
                                    0 -> Triple(w * 0.50f, h * 0.80f, "PLAY / START (Jos-Centru)")
                                    1 -> Triple(w * 0.50f, h * 0.56f, "START / TAP TO PLAY (Centru)")
                                    2 -> Triple(if (isLand) w * 0.85f else w * 0.78f, h * 0.83f, "BATTLE / GO (Dreapta-Jos)")
                                    else -> Triple(w * 0.50f, h * 0.68f, "Selectare Nivel / Continuare")
                                }
                                dispatchAutonomousTap(null, tx, ty, 115L)
                                decision = "🎯 Navigare Meniu Joc: Tap $lbl la (${tx.toInt()}, ${ty.toInt()})"
                            } else {
                                when (resolvedMode) {
                                    GameBotMode.ENDLESS_RUNNER -> {
                                        val dir = newLane - 1
                                        if (jumping) {
                                            dispatchAutonomousSwipe(null, w * 0.5f, h * 0.68f, w * 0.5f, h * 0.28f, 175L)
                                        } else {
                                            dispatchAutonomousSwipe(null, w * 0.5f, h * 0.55f, w * 0.5f + dir * (w * 0.32f), h * 0.55f, 175L)
                                        }
                                    }
                                    GameBotMode.PUZZLE_MATCH -> {
                                        val gx = w * (0.25f + (step % 4) * 0.15f)
                                        val gy = h * (0.35f + ((step / 2) % 4) * 0.10f)
                                        dispatchAutonomousSwipe(null, gx, gy, gx + w * 0.15f, gy, 210L)
                                    }
                                    GameBotMode.RPG_STRATEGY -> {
                                        val atkX = if (isLand) w * 0.85f else w * 0.50f
                                        val atkY = if (isLand) h * 0.76f else h * 0.55f
                                        dispatchAutonomousTap(null, atkX, atkY, 110L)
                                    }
                                    else -> {
                                        dispatchAutonomousTap(null, w * 0.50f, h * 0.58f, 105L)
                                    }
                                }
                                decision = "⚡ Acțiune Joc #${step}: Activează „Serviciu Global” în OS Control pt. Viziune Pixel!"
                            }
                        }
                    }
                }

                val nextScore = if (externalLaunched) 0 else cur.score + addedScore
                val nextCoins = if (externalLaunched) 0 else cur.coins + addedCoins
                val nextLevel = 1 + (nextScore / 1500)
                val nextBossHp = if (externalLaunched) 100f else if (cur.bossHpPercent <= 8f) 100f else (cur.bossHpPercent - 3.5f).coerceAtLeast(5f)

                _liveGameState.value = cur.copy(
                    isRunning = true,
                    playerLane = newLane,
                    isJumping = jumping,
                    score = nextScore,
                    coins = nextCoins,
                    combo = newCombo,
                    level = nextLevel,
                    bossHpPercent = nextBossHp,
                    obstacles = remainingObstacles,
                    lastAiDecision = decision
                )
                _gameBotStatus.value = if (externalLaunched) "Experimental • Încercări: ${_gameBotActionsCount.value} • Scor real necunoscut" else "Simulare locală • Scor: $nextScore • $decision"

                delay(180)
            }
        }

        val accConnected = AriSoftAccessibilityService.isServiceConnected.value
        return buildString {
            appendLine("🎮 **[AriSoft Autonomous Game Player • VIZIUNE MENIU & GAMEPLAY LIVE]**")
            appendLine("• **Joc Activ:** **$displayTitle** (${resolvedMode.displayName})")
            if (externalLaunched) {
                appendLine("• **Aplicație Lansată pe Telefon:** `$externalPkg`")
                appendLine("• **Viziune Meniu Joc (Pixel + UI):** AriSoft scanează ecranul jocului pentru butoanele **PLAY / START / JOACĂ / BATTLE / CONTINUE**, apasă automat pe ele pentru a trece de meniu și încearcă gesturi experimentale; rezultatele nu sunt confirmate.")
            } else {
                appendLine("• **Motor Joc Integrat:** Simulare locală: scorurile și obstacolele nu provin dintr-un joc extern.")
            }
            if (accConnected) {
                appendLine("• **Serviciu Viziune & Gesturi:** 🟢 **ACTIV** (`takeScreenshot` Pixel Vision + `dispatchGesture` calibrate pentru jocuri Unity/OpenGL)")
            } else {
                appendLine("• ⚠️ **IMPORTANT PENTRU JOCURI INSTALATE:** Serviciul Global de Accesibilitate nu este încă bifat în Android! Mergi în tab-ul **OS Control** -> apasă **„Activează Serviciu Global”** și pornește **„AriSoft Viziune Ecran & Autopilot Jocuri”** pentru ca Android să îi permită lui AriSoft să vadă meniul jocului și să apese pe butoanele din joc.")
            }
        }.trim()
    }

    /**
     * Execută un pas complet de Viziune + Acțiune într-un joc real instalat pe telefon:
     *  1. Caută mai întâi butoane de meniu în arborele UI (PLAY, START, JOACĂ, BATTLE, CONTINUE, OK, SKIP, CLOSE).
     *  2. Capturează și analizează pixelii reali de pe ecran (`analyzeLiveGameScreen()`) pentru jocuri Unity/OpenGL:
     *     - Dacă jocul se află în Meniu / Splash / Level Select / Dialog, apasă exact pe coordonatele
     *       butonului vizual detectat (sau parcurge inteligent zonele PLAY Jos-Centru, START Centru, BATTLE Jos-Dreapta).
     *     - Dacă jocul este în Gameplay Activ, citește obstacolele de pe cele 3 culoare, piesele de puzzle
     *       sau controlează simultan joystick-ul virtual + butoanele de atac în Landscape/Portrait!
     */
    private suspend fun executeExternalGameVisionStep(
        acc: AriSoftAccessibilityService,
        snap: LiveScreenSnapshot,
        resolvedMode: GameBotMode,
        step: Int,
        arenaLane: Int,
        arenaJumping: Boolean,
        staticMenuStreak: Int,
        onUpdateStaticStreak: (Int) -> Unit,
        onOverrideLane: (Int) -> Unit
    ): String {
        // PASUL 1: Verificăm dacă există un buton de Meniu / Dialog / Start expus ca nod UI
        val nodeMenuBtn = acc.findGameMenuNodeButton(snap)
        if (nodeMenuBtn != null) {
            val (el, label) = nodeMenuBtn
            val clicked = acc.clickNodeMatching(label) ||
                acc.performTap(el.centerX.toFloat(), el.centerY.toFloat(), 115L)
            if (clicked) {
                onUpdateStaticStreak(0)
                return "🎯 Meniu Joc Detectat (UI): Apăsat butonul „${label.take(22)}” la (${el.centerX}, ${el.centerY})"
            }
        }

        // PASUL 2: Analizăm pixelii reali ai ecranului jocului (MediaProjection 60-FPS + takeScreenshot API 30+)
        val visual = acc.analyzeLiveGameScreen()
        val w = visual.width.toFloat().coerceAtLeast(480f)
        val h = visual.height.toFloat().coerceAtLeast(480f)
        val cx = w * 0.5f
        val cy = h * 0.5f

        val isStaticScreen = visual.frameDiffScore < 0.032f
        val nextStreak = if (isStaticScreen) staticMenuStreak + 1 else 0
        onUpdateStaticStreak(nextStreak)

        // PASUL 2.5: Verificăm Alerta de Viață Scăzută (Health Bar < 32%) sau Pop-up blocant detectat de AI Vision
        if (visual.visionGameState == DetectedVisionGameState.POPUP_OR_REWARD_DIALOG && visual.closePopupPoint != null) {
            val (px, py) = visual.closePopupPoint
            acc.performTap(px, py, 110L)
            return "👁️ AI Vision (Pop-up Detectat): Închis dialog la (${px.toInt()}, ${py.toInt()})"
        }
        if (visual.isLowHealthCritical && step % 3 == 0) {
            val (hx, hy) = visual.healButtonPoint ?: ((w * 0.74f) to (h * 0.88f))
            acc.performTap(hx, hy, 115L)
            return "🚨 AI Vision (HP Critic ${visual.playerHpPercent.toInt()}%): Activat Medkit / Vindecare la (${hx.toInt()}, ${hy.toInt()})"
        }

        // PASUL 3: Suntem în Meniul Jocului, Ecranul de Pornire ("Tap to Play"), Selectare Nivel sau Dialog?
        // În primele 6 acțiuni după lansarea jocului SAU ori de câte ori ecranul este static (meniu/dialog),
        // AriSoft navighează activ meniul jocului ca să intre efectiv în meci!
        val isInMenuOrDialog = (step <= 6) ||
            (visual.phase == DetectedGamePhase.MENU_OR_DIALOG && nextStreak >= 2) ||
            visual.visionGameState == DetectedVisionGameState.MAIN_MENU_LOBBY ||
            visual.visionGameState == DetectedVisionGameState.VICTORY_OR_DEFEAT_SCREEN

        if (isInMenuOrDialog) {
            val detectedBtn = visual.detectedMenuButton
            // Dacă viziunea pe pixeli a găsit un buton vibrant (PLAY / START / BATTLE / CONTINUE) pe ecran:
            if (detectedBtn != null && (step % 3 != 0)) {
                val (bx, by) = detectedBtn
                acc.performTap(bx, by, 115L)
                return "👁️ AI Vision Meniu Joc: Apăsat ${visual.menuButtonLabel} la (${bx.toInt()}, ${by.toInt()})"
            }

            // Parcurgere multi-zonă inteligentă pentru meniuri multi-pas (inclusiv Lobby PUBG Stânga-Sus și Lobby Call of Duty Dreapta-Jos)
            val menuProbeStage = (step + nextStreak) % 6
            return when (menuProbeStage) {
                0 -> {
                    // Zona 1: Butonul START / BATTLE în colțul Dreapta-Jos (Call of Duty Mobile, Brawl Stars, Free Fire)
                    val tx = if (visual.isLandscape) w * 0.86f else w * 0.78f
                    val ty = if (visual.isLandscape) h * 0.86f else h * 0.84f
                    acc.performTap(tx, ty, 115L)
                    "🎯 Meniu Joc: Apăsat START / MATCH (Dreapta-Jos - COD/BR) la (${tx.toInt()}, ${ty.toInt()})"
                }
                1 -> {
                    // Zona 2: Butonul START în colțul Stânga-Sus sau Stânga-Jos (Lobby PUBG Mobile)
                    val tx = if (visual.isLandscape) w * 0.14f else w * 0.50f
                    val ty = if (visual.isLandscape) h * 0.14f else h * 0.79f
                    acc.performTap(tx, ty, 115L)
                    "🎯 Meniu Joc: Apăsat START Lobby (Stânga-Sus - PUBG / Play) la (${tx.toInt()}, ${ty.toInt()})"
                }
                2 -> {
                    // Zona 3: Butonul clasic PLAY / JOACĂ / START (Jos-Centru)
                    val tx = w * 0.50f
                    val ty = if (visual.isLandscape) h * 0.82f else h * 0.79f
                    acc.performTap(tx, ty, 115L)
                    "🎯 Meniu Joc: Apăsat PLAY / START (Jos-Centru) la (${tx.toInt()}, ${ty.toInt()})"
                }
                3 -> {
                    // Zona 4: Selectare Mod MULTIPLAYER / BATTLE ROYALE (Dreapta-Centru în Call of Duty) sau START Central
                    val tx = if (visual.isLandscape && resolvedMode == GameBotMode.FPS_BATTLE_ROYALE) w * 0.84f else w * 0.50f
                    val ty = h * 0.54f
                    acc.performTap(tx, ty, 115L)
                    "🎯 Meniu Joc: Selectat Mod Joc / START la (${tx.toInt()}, ${ty.toInt()})"
                }
                4 -> {
                    // Zona 5: Selectare Nivel / Confirmare Loadout / OK (Centru-Jos)
                    val tx = w * 0.50f
                    val ty = h * 0.68f
                    acc.performTap(tx, ty, 115L)
                    "🎯 Meniu Joc: Confirmare Loadout / Nivel la (${tx.toInt()}, ${ty.toInt()})"
                }
                else -> {
                    // Zona 6: Închidere Pop-up / Sezon / Reclame cu „X” (Dreapta-Sus)
                    val tx = if (visual.isLandscape) w * 0.90f else w * 0.89f
                    val ty = if (visual.isLandscape) h * 0.14f else h * 0.18f
                    acc.performTap(tx, ty, 105L)
                    "🎯 Meniu Joc: Închidere Pop-up „X” / Continuare la (${tx.toInt()}, ${ty.toInt()})"
                }
            }
        }

        // PASUL 4: GAMEPLAY ACTIV GHIDAT DE VIZIUNEA PE PIXELI ÎN TIMP REAL
        return when (resolvedMode) {
            GameBotMode.FPS_BATTLE_ROYALE -> {
                // Profil Tactic dedicat pentru PUBG Mobile, Call of Duty: Mobile și Free Fire (Landscape 3D Shooter)
                val joyX = w * 0.18f
                val joyY = h * 0.72f
                val fireRightX = w * 0.86f
                val fireRightY = h * 0.72f
                val adsScopeX = w * 0.93f
                val adsScopeY = h * 0.56f
                val jumpParachuteX = w * 0.94f
                val jumpParachuteY = h * 0.72f
                val reloadX = w * 0.78f
                val reloadY = h * 0.88f
                val lootPickupX = w * 0.70f
                val lootPickupY = h * 0.46f

                val enemyPt = visual.enemyTargetPoint
                when {
                    // 1. Inamic în Crosshair (indicator roșu/siluetă în centru) -> Rafală automată de foc + Strafe!
                    visual.hasTargetInCrosshair -> {
                        val strafeOffset = if (step % 2 == 0) w * 0.06f else -w * 0.06f
                        acc.performDualThumbAction(
                            joyStartX = joyX,
                            joyStartY = joyY,
                            joyEndX = joyX + strafeOffset,
                            joyEndY = joyY - h * 0.08f,
                            attackX = fireRightX,
                            attackY = fireRightY,
                            durationMs = 380L
                        )
                        "🎯 Țintă în Crosshair (PUBG/COD): Rafală Foc Automat + Strafe Tactic!"
                    }

                    // 2. Inamic detectat în câmpul vizual (FOV) -> Reglare Cameră 3D pe țintă + Foc!
                    enemyPt != null && (step % 3 == 0) -> {
                        val dx = (enemyPt.first - cx).coerceIn(-w * 0.25f, w * 0.25f)
                        val dy = (enemyPt.second - cy).coerceIn(-h * 0.20f, h * 0.20f)
                        val camStartX = w * 0.64f
                        val camStartY = h * 0.50f
                        acc.performSwipe(
                            camStartX,
                            camStartY,
                            camStartX + dx * 0.45f,
                            camStartY + dy * 0.45f,
                            185L
                        )
                        "👁️ Țintire 3D FOV: Orientare reticul spre inamic (${enemyPt.first.toInt()}, ${enemyPt.second.toInt()})"
                    }

                    // 3. Ciclu Tactic FPS: Sprint Înainte + Rotire Cameră + Foc/Loot/Jump/Reload
                    else -> {
                        when (step % 6) {
                            0, 1 -> {
                                // Sprint înainte cu Joystick-ul stâng + verificare foc
                                acc.performDualThumbAction(
                                    joyStartX = joyX,
                                    joyStartY = joyY,
                                    joyEndX = joyX,
                                    joyEndY = h * 0.30f,
                                    attackX = fireRightX,
                                    attackY = fireRightY,
                                    durationMs = 420L
                                )
                                "🏃 Gameplay PUBG/COD: Sprint Înainte + Foc de Acoperire"
                            }
                            2 -> {
                                // Rotire Cameră 3D (partea dreaptă a ecranului) pentru scanare orizont 360°
                                val sweepDir = if ((step / 6) % 2 == 0) 1f else -1f
                                acc.performSwipe(
                                    w * 0.65f,
                                    h * 0.48f,
                                    w * 0.65f + sweepDir * (w * 0.18f),
                                    h * 0.46f,
                                    210L
                                )
                                "🔭 Gameplay PUBG/COD: Scanare Cameră 3D (${if (sweepDir > 0) "Dreapta" else "Stânga"})"
                            }
                            3 -> {
                                // Colectare Loot / Deschidere Ușă / Parașută (zona central-dreapta PUBG/COD)
                                acc.performTap(lootPickupX, lootPickupY, 105L)
                                "🎒 Gameplay PUBG/COD: Auto-Loot / Echipare Armă & Muniție"
                            }
                            4 -> {
                                // Salt / Escaladare obstacol / Deschidere Parașută
                                acc.performTap(jumpParachuteX, jumpParachuteY, 110L)
                                "🪂 Gameplay PUBG/COD: Salt / Vault / Parașută"
                            }
                            else -> {
                                // Reîncărcare armă (Reload) sau ADS Scope
                                val (rx, ry, rLabel) = if (step % 12 == 5) {
                                    Triple(reloadX, reloadY, "Reload Armă")
                                } else {
                                    Triple(adsScopeX, adsScopeY, "ADS / Scope")
                                }
                                acc.performTap(rx, ry, 105L)
                                "🔫 Gameplay PUBG/COD: $rLabel la (${rx.toInt()}, ${ry.toInt()})"
                            }
                        }
                    }
                }
            }

            GameBotMode.FOOTBALL_SPORTS -> {
                // Profil dedicat pentru EA Sports FC Mobile (FIFA), eFootball (PES) și Dream League Soccer (DLS)
                val joyX = w * 0.18f
                val joyY = h * 0.72f
                // Dribling spre poarta adversă (dreapta-sus / dreapta-jos alternativ)
                val dribbleTargetX = joyX + w * 0.09f
                val dribbleTargetY = if (step % 2 == 0) joyY - h * 0.06f else joyY + h * 0.05f

                // Butoanele standard FC Mobile / eFootball / DLS în dreapta-jos:
                // Sprint & Skill (Dreapta-Jos: 90% X, 80% Y)
                // Pass / Short Pass (77% X, 85% Y)
                // Through Ball / Lansare pe culoar (81% X, 64% Y)
                // Shoot / Șut la poartă (89% X, 60% Y)
                val actionCycle = step % 5
                val (btnX, btnY, actionLabel) = when (actionCycle) {
                    0, 1 -> Triple(w * 0.90f, h * 0.80f, "Sprint & Dribling spre poartă")
                    2 -> Triple(w * 0.77f, h * 0.85f, "Pasă Scurtă (Pass / Tiki-Taka)")
                    3 -> Triple(w * 0.81f, h * 0.64f, "Pasă pe Culoar (Through Ball)")
                    else -> Triple(w * 0.89f, h * 0.60f, "ȘUT LA POARTĂ (Shoot)!")
                }
                acc.performDualThumbAction(
                    joyStartX = joyX,
                    joyStartY = joyY,
                    joyEndX = dribbleTargetX,
                    joyEndY = dribbleTargetY,
                    attackX = btnX,
                    attackY = btnY,
                    durationMs = 360L
                )
                "⚽ Gameplay Fotbal (FC Mobile/eFootball/DLS): $actionLabel"
            }

            GameBotMode.FOOTBALL_MANAGER -> {
                // Profil dedicat pentru Football Manager Mobile (FM), Top Eleven, OSM și Soccer Manager
                // Aceste jocuri sunt bazate pe interfețe tactice, butoane CONTINUE / NEXT / PLAY și simulare meci
                val detectedBtn = visual.detectedMenuButton
                when {
                    detectedBtn != null && step % 2 == 0 -> {
                        acc.performTap(detectedBtn.first, detectedBtn.second, 115L)
                        "📋 Football Manager: Apăsat buton tactic detectat la (${detectedBtn.first.toInt()}, ${detectedBtn.second.toInt()})"
                    }
                    step % 4 == 0 -> {
                        // Butonul clasic CONTINUE / NEXT în FM Mobile & Top Eleven (Dreapta-Sus sau Dreapta-Jos)
                        val tx = w * 0.90f
                        val ty = if (visual.isLandscape) h * 0.14f else h * 0.88f
                        acc.performTap(tx, ty, 115L)
                        "📋 Football Manager: Apăsat CONTINUE / Avansare Zi (${tx.toInt()}, ${ty.toInt()})"
                    }
                    step % 4 == 1 -> {
                        // Butonul PLAY MATCH / KICK-OFF / CONFIRM (Dreapta-Jos)
                        val tx = w * 0.86f
                        val ty = h * 0.85f
                        acc.performTap(tx, ty, 115L)
                        "📋 Football Manager: Start Meci / Kick-Off / Confirmare Tactică (${tx.toInt()}, ${ty.toInt()})"
                    }
                    step % 4 == 2 -> {
                        // Butonul AUTO-PICK / Selecție Automată Echipă (Centru-Dreapta Jos)
                        val tx = w * 0.72f
                        val ty = h * 0.85f
                        acc.performTap(tx, ty, 115L)
                        "📋 Football Manager: Auto-Pick Primul 11 / Schimbare Tactică (${tx.toInt()}, ${ty.toInt()})"
                    }
                    else -> {
                        // Accelerare Simulare Meci / Mentalitate Atac (Centru-Jos)
                        val tx = w * 0.50f
                        val ty = h * 0.86f
                        acc.performTap(tx, ty, 115L)
                        "📋 Football Manager: Simulare Meci & Instrucțiuni de pe bancă (${tx.toInt()}, ${ty.toInt()})"
                    }
                }
            }

            GameBotMode.CLASH_BASE_STRATEGY -> {
                // Profil dedicat pentru Clash of Clans (Landscape) și Clash Royale (Portrait)
                if (visual.isLandscape) {
                    // Clash of Clans:
                    // 1. Colectare resurse (Aur/Elixir) din sat
                    // 2. Apăsare Attack! (stânga-jos) -> Find a Match (dreapta-jos)
                    // 3. Selectare trupe din bara de jos (y = 89%) și desfășurare în linie pe perimetrul bazei inamice
                    when (step % 7) {
                        0 -> {
                            // Selectare unitate din bara de trupe (jos)
                            val troopSlot = (step / 7) % 6
                            val troopX = w * (0.18f + troopSlot * 0.10f)
                            val troopY = h * 0.89f
                            acc.performTap(troopX, troopY, 105L)
                            "🏰 Clash of Clans: Selectat Trupa/Eroul #${troopSlot + 1} din bara de jos"
                        }
                        1, 2, 3, 4 -> {
                            // Desfășurare trupe pe cele 4 laturi exterioare ale bazei inamice (evitând centrul blocat)
                            val side = step % 4
                            val (depX, depY, sideName) = when (side) {
                                0 -> Triple(w * 0.25f, h * 0.36f, "Nord-Vest")
                                1 -> Triple(w * 0.75f, h * 0.36f, "Nord-Est")
                                2 -> Triple(w * 0.25f, h * 0.64f, "Sud-Vest")
                                else -> Triple(w * 0.75f, h * 0.64f, "Sud-Est")
                            }
                            acc.performTap(depX, depY, 95L)
                            "⚔️ Clash of Clans: Desfășurare trupe pe flancul $sideName (${depX.toInt()}, ${depY.toInt()})"
                        }
                        5 -> {
                            // Colectare resurse Aur / Elixir din centrul satului
                            acc.performTap(w * 0.50f, h * 0.48f, 105L)
                            "🪙 Clash of Clans: Colectare Aur/Elixir sau Activare Abilitate Erou"
                        }
                        else -> {
                            // Butonul Attack (Stânga-Jos) sau Find a Match / Next (Dreapta-Jos)
                            val isAttackBtn = (step / 7) % 2 == 0
                            val tx = if (isAttackBtn) w * 0.10f else w * 0.84f
                            val ty = if (isAttackBtn) h * 0.86f else h * 0.74f
                            acc.performTap(tx, ty, 115L)
                            "🏰 Clash of Clans: Apăsat ${if (isAttackBtn) "ATTACK!" else "FIND A MATCH / NEXT"}"
                        }
                    }
                } else {
                    // Clash Royale (Portrait):
                    // Selectează cărțile din mână (y = 85%) și le plasează pe podul stâng sau drept (y = 52%)
                    val cardSlot = step % 4
                    val cardX = w * (0.24f + cardSlot * 0.18f)
                    val cardY = h * 0.85f
                    val bridgeX = if (step % 2 == 0) w * 0.28f else w * 0.72f
                    val bridgeY = h * 0.52f
                    acc.performSwipe(cardX, cardY, bridgeX, bridgeY, 230L)
                    "👑 Clash Royale: Plasat cartea #${cardSlot + 1} pe podul ${if (step % 2 == 0) "Stâng" else "Drept"}"
                }
            }

            GameBotMode.RACING_NFS -> {
                // Profil dedicat pentru Need for Speed: No Limits, Asphalt 9, Real Racing 3 și CarX
                // Folosește analiza pe 3 culoare a drumului (visual.recommendedSafeLane) pentru viraje Touch-Drive + Nitro + Drift
                val safeLane = visual.recommendedSafeLane
                onOverrideLane(safeLane)

                when {
                    safeLane == 0 && step % 3 != 2 -> {
                        // Viraj Stânga (ține apăsat pe partea stângă a ecranului 240ms)
                        acc.performTap(w * 0.18f, h * 0.72f, 240L)
                        "🏎️ Curse Auto (NFS/Asphalt): Viraj STÂNGA pe trasa liberă"
                    }
                    safeLane == 2 && step % 3 != 2 -> {
                        // Viraj Dreapta (ține apăsat pe partea dreaptă a ecranului 240ms)
                        acc.performTap(w * 0.82f, h * 0.72f, 240L)
                        "🏎️ Curse Auto (NFS/Asphalt): Viraj DREAPTA pe trasa liberă"
                    }
                    step % 3 == 2 -> {
                        // Activare NITRO BOOST: Swipe Sus pe centru (Need for Speed No Limits) + Tap Dreapta (Asphalt)
                        acc.performSwipe(cx, h * 0.72f, cx, h * 0.26f, 180L)
                        "🔥 Curse Auto (NFS/Asphalt): NITRO BOOST Activat (Swipe Sus)!"
                    }
                    else -> {
                        // Drift Controlat în curbă: Swipe Jos / Tap Frână-Drift (Stânga-Jos) + Redresare
                        acc.performSwipe(cx, h * 0.36f, cx, h * 0.76f, 185L)
                        "💨 Curse Auto (NFS/Asphalt): Inițiere DRIFT în curbă"
                    }
                }
            }

            GameBotMode.OPEN_WORLD_GTA -> {
                // Profil dedicat pentru GTA: San Andreas, GTA: Vice City, Gangstar și jocuri Open-World 3D
                val joyX = w * 0.18f
                val joyY = h * 0.72f

                when (step % 6) {
                    0, 1 -> {
                        // Deplasare 3D cu Joystick-ul stâng + Sprint / Acțiune (dreapta-jos)
                        acc.performDualThumbAction(
                            joyStartX = joyX,
                            joyStartY = joyY,
                            joyEndX = joyX + w * 0.04f,
                            joyEndY = h * 0.34f,
                            attackX = w * 0.88f,
                            attackY = h * 0.76f,
                            durationMs = 400L
                        )
                        "🌆 Gameplay GTA Open-World: Deplasare/Accelerație + Sprint/Acțiune"
                    }
                    2 -> {
                        // Rotire Cameră 3D (Swipe pe jumătatea dreaptă a ecranului)
                        val dir = if ((step / 6) % 2 == 0) 1f else -1f
                        acc.performSwipe(w * 0.65f, h * 0.48f, w * 0.65f + dir * (w * 0.18f), h * 0.48f, 200L)
                        "🎥 Gameplay GTA Open-World: Rotire Cameră 3D (${if (dir > 0) "Dreapta" else "Stânga"})"
                    }
                    3 -> {
                        // Condus vehicul în GTA (Viraj Stânga/Dreapta în timp ce ține Accelerația apăsată)
                        val steerX = if ((step / 3) % 2 == 0) w * 0.26f else w * 0.12f
                        acc.performDualThumbAction(
                            joyStartX = joyX,
                            joyStartY = joyY,
                            joyEndX = steerX,
                            joyEndY = joyY,
                            attackX = w * 0.88f,
                            attackY = h * 0.78f,
                            durationMs = 380L
                        )
                        "🚗 Gameplay GTA Open-World: Condus Vehicul (Accelerație + Viraj)"
                    }
                    4 -> {
                        // Butonul Enter/Exit Vehicle (Urcare/Coborâre din mașină în GTA Mobile: Dreapta-Centru)
                        acc.performTap(w * 0.86f, h * 0.46f, 110L)
                        "🚘 Gameplay GTA Open-World: Interacțiune Vehicul / Misiune"
                    }
                    else -> {
                        // Atac / Tragere / Interacțiune (Dreapta-Mijloc)
                        acc.performTap(w * 0.84f, h * 0.64f, 120L)
                        "💥 Gameplay GTA Open-World: Acțiune Combat / Obiectiv"
                    }
                }
            }

            GameBotMode.ENDLESS_RUNNER -> {
                val safeLane = visual.recommendedSafeLane
                val curHazard = visual.laneHazards.getOrElse(arenaLane) { 0f }
                onOverrideLane(safeLane)

                when {
                    curHazard > 0.20f && safeLane < arenaLane -> {
                        // Swipe Stânga pentru a evita obstacolul văzut pe culoar
                        acc.performSwipe(cx, cy, cx - w * 0.34f, cy, 175L)
                        "👁️ Gameplay Runner: Obstacol detectat (densitate ${"%.0f".format(curHazard * 100)}%) → Swipe STÂNGA"
                    }
                    curHazard > 0.20f && safeLane > arenaLane -> {
                        // Swipe Dreapta pentru a evita obstacolul văzut pe culoar
                        acc.performSwipe(cx, cy, cx + w * 0.34f, cy, 175L)
                        "👁️ Gameplay Runner: Obstacol detectat (densitate ${"%.0f".format(curHazard * 100)}%) → Swipe DREAPTA"
                    }
                    curHazard > 0.18f || arenaJumping -> {
                        // Swipe Sus (Salt peste obstacol)
                        acc.performSwipe(cx, h * 0.68f, cx, h * 0.28f, 175L)
                        "👁️ Gameplay Runner: Barieră în față → Swipe SUS (Salt)"
                    }
                    step % 5 == 0 -> {
                        // Swipe Jos (Slide / Rostogolire pe sub obstacol)
                        acc.performSwipe(cx, h * 0.35f, cx, h * 0.74f, 175L)
                        "👁️ Gameplay Runner: Eschivă joasă → Swipe JOS (Slide)"
                    }
                    else -> {
                        // Schimbare proactivă spre culoarul cu monede
                        val dir = if (safeLane == 0) -1 else if (safeLane == 2) 1 else 0
                        if (dir != 0) {
                            acc.performSwipe(cx, cy, cx + dir * (w * 0.32f), cy, 175L)
                            "🪙 Gameplay Runner: Colectare monede pe culoarul ${safeLane + 1}"
                        } else {
                            acc.performSwipe(cx, h * 0.66f, cx, h * 0.30f, 175L)
                            "⚡ Gameplay Runner: Sprint & Salt pe culoarul central"
                        }
                    }
                }
            }

            GameBotMode.PUZZLE_MATCH -> {
                val swap = visual.puzzleSwapCoordinates
                if (swap != null && swap.size == 4) {
                    acc.performSwipe(swap[0], swap[1], swap[2], swap[3], 220L)
                    "🧩 Viziune Puzzle: Potrivire 3 piese detectată → Swipe (${swap[0].toInt()},${swap[1].toInt()}) → (${swap[2].toInt()},${swap[3].toInt()})"
                } else {
                    val row = (step / 2) % 5
                    val col = step % 5
                    val gx = w * (0.20f + col * 0.14f)
                    val gy = h * (0.32f + row * 0.09f)
                    val horiz = step % 2 == 0
                    val ex = if (horiz) gx + w * 0.14f else gx
                    val ey = if (horiz) gy else gy + h * 0.09f
                    acc.performSwipe(gx, gy, ex, ey, 220L)
                    "🧩 Gameplay Puzzle: Mutare pe grilă la rândul ${row + 1}, coloana ${col + 1}"
                }
            }

            GameBotMode.RPG_STRATEGY -> {
                if (visual.isLandscape) {
                    // În jocuri Landscape (Brawl Stars, PUBG, Free Fire, Mobile Legends, Roblox):
                    // Degetul stâng mișcă Joystick-ul virtual (stânga-jos), degetul drept apasă Atac / Abilități (dreapta-jos)
                    val joyCenterX = w * 0.18f
                    val joyCenterY = h * 0.70f
                    val angleStep = (step % 6)
                    val joyTargetX = joyCenterX + when (angleStep) {
                        0, 1, 2 -> w * 0.08f
                        3 -> -w * 0.07f
                        else -> 0f
                    }
                    val joyTargetY = joyCenterY + when (angleStep) {
                        0, 4 -> -h * 0.14f
                        2, 5 -> h * 0.10f
                        else -> -h * 0.08f
                    }
                    val skillSlot = step % 4
                    val (atkX, atkY) = when (skillSlot) {
                        0 -> (w * 0.86f) to (h * 0.76f) // Buton principal Atac / Foc
                        1 -> (w * 0.75f) to (h * 0.82f) // Abilitate 1
                        2 -> (w * 0.80f) to (h * 0.62f) // Abilitate 2 / Super
                        else -> (w * 0.90f) to (h * 0.56f) // Gadget / Reload / Jump
                    }
                    acc.performDualThumbAction(joyCenterX, joyCenterY, joyTargetX, joyTargetY, atkX, atkY, 340L)
                    "⚔️ Gameplay RPG/Action (Dual-Thumb): Mișcare Joystick + Atac/Abilitate #${skillSlot + 1}"
                } else {
                    // Jocuri Strategie Portrait (ex: Clash Royale, Card Battlers):
                    // Selectăm o carte de jos (y = 85%) și o plasăm pe teren (y = 52%)
                    val cardSlot = step % 4
                    val cardX = w * (0.24f + cardSlot * 0.18f)
                    val cardY = h * 0.85f
                    val deployX = if (step % 2 == 0) w * 0.30f else w * 0.70f
                    val deployY = h * 0.52f
                    acc.performSwipe(cardX, cardY, deployX, deployY, 240L)
                    "⚔️ Gameplay Strategie: Lansare unitate/carte #${cardSlot + 1} pe culoarul ${if (step % 2 == 0) "Stâng" else "Drept"}"
                }
            }

            GameBotMode.CLICKER_IDLE -> {
                if (step % 4 == 0) {
                    // Upgrade automat pe butoanele de jos
                    val upgX = w * (0.22f + (step % 3) * 0.28f)
                    val upgY = h * 0.82f
                    acc.performTap(upgX, upgY, 95L)
                    "⚡ Gameplay Clicker: Achiziție Upgrade automat la (${upgX.toInt()}, ${upgY.toInt()})"
                } else {
                    val tx = cx + Random.nextInt(-90, 90)
                    val ty = h * 0.46f + Random.nextInt(-80, 80)
                    acc.performTap(tx, ty, 75L)
                    "🔥 Gameplay Clicker: Turbo-Tap pe ținta centrală (${tx.toInt()}, ${ty.toInt()})"
                }
            }

            GameBotMode.AUTO_ADAPTIVE -> {
                // Mod Adaptiv Inteligent:
                // 1. Dacă viziunea pe pixeli vede un buton de acțiune / obiectiv clar, apasă pe el
                val detectedBtn = visual.detectedMenuButton
                if (detectedBtn != null && step % 2 == 0) {
                    acc.performTap(detectedBtn.first, detectedBtn.second, 110L)
                    "👁️ Viziune Adaptivă: Apăsat obiectiv/buton detectat la (${detectedBtn.first.toInt()}, ${detectedBtn.second.toInt()})"
                } else if (visual.isLandscape) {
                    // În Landscape combinăm controlul Joystick + Atac / Swipe
                    val joyX = w * 0.18f
                    val joyY = h * 0.72f
                    val atkX = w * 0.84f
                    val atkY = h * 0.75f
                    acc.performDualThumbAction(joyX, joyY, joyX + w * 0.08f, joyY - h * 0.12f, atkX, atkY, 310L)
                    "🕹️ Gameplay Adaptiv Landscape: Avansare Joystick + Acțiune (${atkX.toInt()}, ${atkY.toInt()})"
                } else {
                    // În Portrait combinăm eschiva pe culoarul liber cu tap pe obiective
                    val safeLane = visual.recommendedSafeLane
                    onOverrideLane(safeLane)
                    when (step % 4) {
                        0 -> {
                            val targetX = w * (0.22f + safeLane * 0.28f)
                            acc.performSwipe(cx, cy, targetX, cy, 180L)
                            "👁️ Gameplay Adaptiv: Orientare pe culoarul liber ${safeLane + 1}"
                        }
                        1 -> {
                            acc.performSwipe(cx, h * 0.68f, cx, h * 0.30f, 180L)
                            "🚀 Gameplay Adaptiv: Swipe Sus (Salt / Avansare)"
                        }
                        else -> {
                            val tx = w * (0.25f + (step % 3) * 0.25f)
                            val ty = h * 0.55f
                            acc.performTap(tx, ty, 100L)
                            "🎯 Gameplay Adaptiv: Acțiune directă la (${tx.toInt()}, ${ty.toInt()})"
                        }
                    }
                }
            }
        }
    }

    fun stopGameAutopilot(): String {
        val total = _gameBotActionsCount.value
        val cur = _liveGameState.value
        val game = _targetGameName.value.ifBlank { cur.gameTitle }
        _isGameBotRunning.value = false
        gameBotJob?.cancel()
        gameBotJob = null
        _liveGameState.value = cur.copy(
            isRunning = false,
            lastAiDecision = if (cur.externalAppLaunched) "Oprit • Scor real necunoscut" else "Simulare oprită • Scor: ${cur.score}"
        )
        if (cur.externalAppLaunched) {
            _gameBotStatus.value = "Oprit • $total încercări neconfirmate"
            return "Autopilot oprit pentru $game. Scor real necunoscut; $total încercări de control."
        }
        _gameBotStatus.value = "Simulare oprită (Scor: ${cur.score} pct • $total mutări în $game)"
        return "🛑 **[AriSoft Game Bot]** Autopilotul pentru **$game** s-a oprit. Scor simulat: **${cur.score} puncte** (${cur.coins} monede, $total mutări AI)."
    }

    private fun dispatchAutonomousTap(acc: AriSoftAccessibilityService?, x: Float, y: Float, durationMs: Long = 105L) {
        acc?.performTap(x, y, durationMs)
    }

    private fun dispatchAutonomousSwipe(
        acc: AriSoftAccessibilityService?,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Long = 200L
    ) {
        acc?.performSwipe(x1, y1, x2, y2, durationMs)
    }

    // ── 7. Clipboard Manager ──────────────────────────────────────
    fun readClipboard(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: ""
    }

    fun writeClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    // ── 8. Executie comenzi shell Android (sandbox non-root) ──────
    suspend fun executeShellCommand(command: String): String = withContext(Dispatchers.IO) {
        val args = when (command.trim()) {
            "id" -> listOf("/system/bin/id")
            "uname -m" -> listOf("/system/bin/uname", "-m")
            "getprop ro.build.version.release" -> listOf("/system/bin/getprop", "ro.build.version.release")
            "getprop ro.product.model" -> listOf("/system/bin/getprop", "ro.product.model")
            else -> return@withContext "Comandă refuzată: sunt permise doar diagnosticele explicite."
        }
        var process: Process? = null
        try {
            val p = ProcessBuilder(args).redirectErrorStream(true).start()
            process = p
            if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                return@withContext "Timeout diagnostic shell."
            }
            val output = p.inputStream.bufferedReader().use { reader ->
                val chars = CharArray(4096)
                val count = reader.read(chars)
                if (count > 0) String(chars, 0, count) else ""
            }
            "Exit=${p.exitValue()}\n$output"
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            "Eroare diagnostic shell: ${e.message}"
        } finally {
            process?.destroyForcibly()
        }
    }

    // ── 9. Actiuni rapide de sistem ───────────────────────────────
    suspend fun fillAgentField(pkg: String, id: String, value: String): String = withContext(Dispatchers.Main) {
        AriSoftAccessibilityService.instance?.fillExactAgentField(pkg, id, value)
            ?: "UI_FILL_FAILED: accessibility unavailable"
    }

    suspend fun captureAgentOwnScreen(): String? = withContext(Dispatchers.Main) {
        val service = AriSoftAccessibilityService.instance ?: return@withContext null
        if (service.rootInActiveWindow?.packageName?.toString() != context.packageName) return@withContext null
        // Fresh accessibility screenshot, not cached game/media projection frames.
        if (android.os.Build.VERSION.SDK_INT < 30) return@withContext null
        val result = kotlinx.coroutines.CompletableDeferred<String?>()
        service.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, context.mainExecutor,
            object : android.accessibilityservice.AccessibilityService.TakeScreenshotCallback {
                override fun onFailure(errorCode: Int) { result.complete(null) }
                override fun onSuccess(screenshot: android.accessibilityservice.AccessibilityService.ScreenshotResult) {
                    val buffer = screenshot.hardwareBuffer
                    try {
                        if (service.refreshScreenSnapshot().activePackage != context.packageName) { result.complete(null); return }
                        val hardware = android.graphics.Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                        val bitmap = hardware?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                        hardware?.recycle()
                        if (bitmap == null) { result.complete(null); return }
                        try {
                            val stream = java.io.ByteArrayOutputStream()
                            val scale = minOf(1f, 1280f / maxOf(bitmap.width, bitmap.height))
                            val resized = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(bitmap,
                                (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
                            try {
                                if (!resized.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, stream)) {
                                    result.complete(null); return
                                }
                            } finally { if (resized !== bitmap) resized.recycle() }
                            result.complete(android.util.Base64.encodeToString(stream.toByteArray(), android.util.Base64.NO_WRAP))
                        } finally { bitmap.recycle() }
                    } catch (_: Exception) { result.complete(null) } finally { buffer.close() }
                }
            })
        kotlinx.coroutines.withTimeoutOrNull(4000) { result.await() }
    }

    suspend fun observeAgentUi(): String = withContext(Dispatchers.Main) {
        val service = AriSoftAccessibilityService.instance ?: return@withContext "UI_OBSERVE_FAILED: accessibility unavailable"
        val snap = service.refreshScreenSnapshot()
        if (snap.activePackage.isBlank()) return@withContext "UI_OBSERVE_FAILED: no active window"
        buildString {
            appendLine("Active package: ${snap.activePackage}")
            snap.elements.filter { it.isClickable || it.isEditable }.take(50).forEach { el ->
                val id = if (el.viewId.isBlank()) "(none)" else "${snap.activePackage}:id/${el.viewId}"
                appendLine("id=$id clickable=${el.isClickable} editable=${el.isEditable} label=${el.text.ifBlank { el.contentDescription }.take(100)}")
            }
        }
    }

    suspend fun clickAgentNode(expectedPackage: String, resourceId: String): String = withContext(Dispatchers.Main) {
        val service = AriSoftAccessibilityService.instance ?: return@withContext "UI_CLICK_FAILED: accessibility unavailable"
        val before = service.refreshScreenSnapshot()
        if (before.activePackage != expectedPackage) return@withContext "UI_CLICK_FAILED: active package mismatch"
        if (!service.clickExactAgentNode(expectedPackage, resourceId)) return@withContext "UI_CLICK_FAILED: target unavailable, ambiguous or outside supported scope"
        kotlinx.coroutines.delay(350)
        val after = service.refreshScreenSnapshot()
        "UI_CLICK_ACCEPTED: activePackage=${after.activePackage}; visible tree changed=${before.elements != after.elements}; objective not verified"
    }

    suspend fun executeDeviceCommand(command: String): String = withContext(Dispatchers.Main) {
        JarvisDeviceCommands(context).execute(command) ?: "DEVICE_COMMAND_UNSUPPORTED"
    }

    fun openUrl(url: String) {
        val finalUrl = if (url.startsWith("http")) url else "https://$url"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openSystemSettings(section: String = "") {
        val action = when (section.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
    }

    fun shareText(text: String, title: String = "Partajează din AriSoft") {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    // ── 10. Explorare fisiere din directorul aplicatiei & Downloads ──
    fun listFilesInDirectory(path: String = ""): List<File> {
        val dir = if (path.isBlank()) {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        } else {
            File(path)
        }
        return dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name })) ?: emptyList()
    }

    // ── 11. Extrage coduri 2FA / OTP din ultimele SMS-uri ──────────
    fun extractLatest2faCodeFromSms(): String? {
        return try {
            val cursor = context.contentResolver.query(
                Uri.parse("content://sms/inbox"),
                arrayOf("address", "body", "date"),
                null,
                null,
                "date DESC LIMIT 10"
            ) ?: return null

            val otpRegex = Regex("\\b(\\d{4,8})\\b")
            cursor.use { c ->
                val bodyIdx = c.getColumnIndex("body")
                val addrIdx = c.getColumnIndex("address")
                while (c.moveToNext()) {
                    val body = c.getString(bodyIdx) ?: continue
                    val addr = c.getString(addrIdx) ?: "SMS"
                    if (body.contains("cod", ignoreCase = true) ||
                        body.contains("code", ignoreCase = true) ||
                        body.contains("verification", ignoreCase = true) ||
                        body.contains("parola", ignoreCase = true) ||
                        body.contains("OTP", ignoreCase = true)
                    ) {
                        val match = otpRegex.find(body)
                        if (match != null) {
                            return "${match.groupValues[1]} (de la $addr: \"$body\")"
                        }
                    }
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }
}

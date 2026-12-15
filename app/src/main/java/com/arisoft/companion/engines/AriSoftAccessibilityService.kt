package com.arisoft.companion.engines

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// ══════════════════════════════════════════════════════════════════════════════
// AriSoft REAL-TIME SCREEN VISION, PIXEL ANALYZER & AUTONOMOUS GAME SERVICE
//
// Permite asistentului AriSoft:
//   1. Să vadă în timp real tot ce se află pe ecranul telefonului:
//      - Atât prin arborele UI (AccessibilityNodeInfo pe toate ferestrele active)
//      - Cât și prin captură reală de pixeli (takeScreenshot API 30+) pentru jocuri
//        Unity / Unreal / OpenGL / Vulkan care nu expun noduri de text clasice!
//   2. Să detecteze meniul jocului (butoane PLAY, START, JOACĂ, BATTLE, CONTINUE,
//      SKIP, OK, CLAIM, închidere reclame/pop-up „X”), să apese pe ele pentru a
//      intra efectiv în meci/nivel și să joace autonom în timp real.
//   3. Să execute gesturi reale calibrate pentru Unity/OpenGL (tap ferm cu micro-drag,
//      double-tap, swipe 4-direcții, control joystick virtual + abilități).
// ══════════════════════════════════════════════════════════════════════════════

data class ScreenUiElement(
    val text: String,
    val contentDescription: String,
    val className: String,
    val viewId: String,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val bounds: String,
    val centerX: Int,
    val centerY: Int,
    val width: Int = 0,
    val height: Int = 0
)

data class LiveScreenSnapshot(
    val timestamp: Long = System.currentTimeMillis(),
    val activePackage: String = "",
    val activeWindowTitle: String = "",
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2400,
    val isLandscape: Boolean = false,
    val elements: List<ScreenUiElement> = emptyList()
)

enum class DetectedGamePhase {
    LOADING_OR_SPLASH,
    MENU_OR_DIALOG,
    ACTIVE_GAMEPLAY
}

data class GameVisualAnalysis(
    val width: Int,
    val height: Int,
    val isLandscape: Boolean,
    val phase: DetectedGamePhase,
    val frameDiffScore: Float,
    val detectedMenuButton: Pair<Float, Float>? = null,
    val menuButtonLabel: String = "",
    val laneHazards: FloatArray = floatArrayOf(0f, 0f, 0f),
    val laneHasCoin: BooleanArray = booleanArrayOf(false, false, false),
    val recommendedSafeLane: Int = 1,
    val puzzleSwapCoordinates: FloatArray? = null,
    val enemyTargetPoint: Pair<Float, Float>? = null,
    val hasTargetInCrosshair: Boolean = false,
    val playerHpPercent: Float = 100f,
    val enemyHpPercent: Float = 100f,
    val secondaryBarPercent: Float = 100f,
    val isLowHealthCritical: Boolean = false,
    val visionGameState: DetectedVisionGameState = DetectedVisionGameState.MAIN_MENU_LOBBY,
    val detectedUiButtons: List<DetectedGameUiButton> = emptyList(),
    val healButtonPoint: Pair<Float, Float>? = null,
    val closePopupPoint: Pair<Float, Float>? = null,
    val aiVisionDirective: String = ""
)

class AriSoftAccessibilityService : AccessibilityService() {
 fun sendVerifiedWhatsAppDraft(expectedPackage:String,phone:String,body:String):Boolean {
  val root=rootInActiveWindow?:return false
  try {
   val pkg=root.packageName?.toString()?:return false
   if(pkg!=expectedPackage || pkg !in setOf("com.whatsapp","com.whatsapp.w4b"))return false
   if(getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked)return false
   fun nodes(id:String)=root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").orEmpty()
   val headers=nodes("conversation_contact_name")
   val drafts=nodes("entry")
   val buttons=nodes("send")
   try {
    val header=headers.singleOrNull()?:return false
    val draft=drafts.singleOrNull()?:return false
    val button=buttons.singleOrNull()?:return false
    if(!header.refresh()||!draft.refresh()||!button.refresh())return false
    if(!WhatsAppHeader.matchesNumber(phone,header.text,header.contentDescription))return false
    if(!header.isVisibleToUser||!draft.isVisibleToUser||!draft.isEditable||draft.isPassword||draft.text?.toString()!=body)return false
    if(!button.isVisibleToUser||!button.isEnabled||!button.isClickable||button.packageName?.toString()!=pkg)return false
    return button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
   }finally{(headers+drafts+buttons).forEach{it.recycle()}}
  }finally{root.recycle()}
 }



    companion object {
        @Volatile
        var instance: AriSoftAccessibilityService? = null
            private set

        private val _latestSnapshot = MutableStateFlow(LiveScreenSnapshot())
        val latestSnapshot: StateFlow<LiveScreenSnapshot> = _latestSnapshot.asStateFlow()

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        private val _lastForegroundPackage = MutableStateFlow("")
        val lastForegroundPackage: StateFlow<String> = _lastForegroundPackage.asStateFlow()
    }

    @Volatile
    private var lastCapturedBitmap: Bitmap? = null

    @Volatile
    private var lastCaptureTimeMs: Long = 0L

    private var previousFrameLumaSignature: IntArray? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isServiceConnected.value = true
        refreshScreenSnapshot()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() &&
            !pkg.contains("systemui", ignoreCase = true) &&
            !pkg.contains("inputmethod", ignoreCase = true)
        ) {
            _lastForegroundPackage.value = pkg
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED
        ) {
            refreshScreenSnapshot(pkg)
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        _isServiceConnected.value = false
        _latestSnapshot.value = LiveScreenSnapshot(timestamp = 0L)
        _lastForegroundPackage.value = ""
        lastCapturedBitmap = null
        previousFrameLumaSignature = null
    }

    /**
     * Returnează dimensiunile reale ale ecranului în orientarea curentă (Portrait sau Landscape).
     */
    fun getLiveDisplaySize(): Pair<Int, Int> {
        return try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.currentWindowMetrics.bounds
                val w = bounds.width()
                val h = bounds.height()
                w to h
            } else {
                val dm = DisplayMetrics()
                @Suppress("DEPRECATION")
                wm.defaultDisplay.getRealMetrics(dm)
                dm.widthPixels to dm.heightPixels
            }
        } catch (_: Exception) {
            val dm = resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
    }

    fun fillExactAgentField(expectedPackage: String, resourceId: String, value: String): String {
        if (expectedPackage != packageName || !resourceId.startsWith("$expectedPackage:id/")) return "UI_FILL_FAILED: unsupported target"
        if (getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) return "UI_FILL_FAILED: locked"
        val root = rootInActiveWindow ?: return "UI_FILL_FAILED: no active window"
        if (root.packageName?.toString() != expectedPackage) return "UI_FILL_FAILED: package mismatch"
        val node = root.findAccessibilityNodeInfosByViewId(resourceId).filter {
            it.isVisibleToUser && it.isEnabled && it.isEditable && !it.isPassword && it.packageName?.toString() == expectedPackage
        }.singleOrNull() ?: return "UI_FILL_FAILED: ambiguous or unavailable field"
        if (!node.refresh() || !node.isEditable || node.isPassword || !node.isEnabled || !node.isVisibleToUser) return "UI_FILL_FAILED: stale field"
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "UI_FILL_FAILED: action rejected"
        return if (node.refresh() && node.text?.toString() == value) "UI_FILL_VERIFIED: exact text readback"
        else "UI_FILL_ACCEPTED: readback not verified"
    }

    fun clickExactAgentNode(expectedPackage: String, resourceId: String): Boolean {
        if (expectedPackage.isBlank() || !resourceId.startsWith("$expectedPackage:id/")) return false
        // Restrict generic autonomous clicks to AriSoft's own interface.
        if (expectedPackage != packageName) return false
        if (getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) return false
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != expectedPackage) return false
        val matches = root.findAccessibilityNodeInfosByViewId(resourceId).filter {
            it.isVisibleToUser && it.isEnabled && it.isClickable && !it.isPassword && !it.isEditable &&
                it.packageName?.toString() == expectedPackage
        }
        val node = matches.singleOrNull() ?: return false
        if (!node.refresh() || !node.isVisibleToUser || !node.isEnabled || !node.isClickable || node.isPassword || node.isEditable) return false
        if (rootInActiveWindow?.packageName?.toString() != expectedPackage) return false
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    fun refreshScreenSnapshot(fallbackPkg: String = ""): LiveScreenSnapshot {
        val (screenW, screenH) = getLiveDisplaySize()
        val isLand = screenW > screenH

        val collected = mutableListOf<ScreenUiElement>()
        var detectedPkg = ""

        // Inspect only the active window.
        try {
            val activeRoot = rootInActiveWindow
            if (activeRoot != null) {
                val rPkg = activeRoot.packageName?.toString().orEmpty()
                if (rPkg.isNotBlank()) {
                    detectedPkg = rPkg
                }
                if (collected.isEmpty()) {
                    traverseNode(activeRoot, collected, 0)
                }
            }
        } catch (_: Exception) {}

        if (detectedPkg.isNotBlank() &&
            !detectedPkg.contains("systemui", ignoreCase = true) &&
            !detectedPkg.contains("inputmethod", ignoreCase = true)
        ) {
            _lastForegroundPackage.value = detectedPkg
        }

        val snap = LiveScreenSnapshot(
            timestamp = System.currentTimeMillis(),
            activePackage = detectedPkg,
            activeWindowTitle = collected.firstOrNull { it.text.isNotBlank() }?.text ?: detectedPkg,
            screenWidth = screenW,
            screenHeight = screenH,
            isLandscape = isLand,
            elements = collected.distinctBy { "${it.text}|${it.contentDescription}|${it.bounds}" }.take(100)
        )
        _latestSnapshot.value = snap
        return snap
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo?,
        out: MutableList<ScreenUiElement>,
        depth: Int
    ) {
        if (node == null || depth > 16 || out.size >= 100) return
        if (node.isPassword || !node.isVisibleToUser) return
        val txt = if (node.isEditable) "" else node.text?.toString()?.trim().orEmpty()
        val desc = if (node.isEditable) "" else node.contentDescription?.toString()?.trim().orEmpty()
        val cls = node.className?.toString()?.substringAfterLast('.') ?: "View"
        val id = node.viewIdResourceName?.substringAfterLast('/') ?: ""

        val rect = Rect()
        node.getBoundsInScreen(rect)

        if ((txt.isNotBlank() || desc.isNotBlank() || id.isNotBlank() || node.isClickable || node.isEditable) &&
            rect.width() > 8 && rect.height() > 8
        ) {
            out.add(
                ScreenUiElement(
                    text = txt,
                    contentDescription = desc,
                    className = cls,
                    viewId = id,
                    isClickable = node.isClickable,
                    isEditable = node.isEditable,
                    bounds = "[${rect.left},${rect.top} - ${rect.right},${rect.bottom}]",
                    centerX = rect.centerX(),
                    centerY = rect.centerY(),
                    width = rect.width(),
                    height = rect.height()
                )
            )
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = try {
                node.getChild(i)
            } catch (_: Exception) {
                null
            }
            if (child != null) {
                traverseNode(child, out, depth + 1)
            }
        }
    }

    /**
     * Capturează în timp real imaginea de pe ecran (inclusiv jocuri Unity / OpenGL / Vulkan):
     *   - Prioritar: folosește cadrul 60-FPS din MediaProjection API (VirtualDisplay + ImageReader) dacă este activ.
     *   - Fallback automat: folosește AccessibilityService.takeScreenshot (API 30+).
     */
    suspend fun captureLiveGameBitmap(): Bitmap? {
        val projectedBmp = MediaProjectionVisionEngine.getLatestProjectedBitmap()
        if (projectedBmp != null && !projectedBmp.isRecycled) {
            lastCapturedBitmap = projectedBmp
            lastCaptureTimeMs = System.currentTimeMillis()
            return projectedBmp
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val now = System.currentTimeMillis()
        // Respectăm rata de captură Android (~650ms între screenshot-uri)
        if (now - lastCaptureTimeMs < 650L && lastCapturedBitmap != null) {
            return lastCapturedBitmap
        }

        val deferred = CompletableDeferred<Bitmap?>()
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBuffer = screenshot.hardwareBuffer
                        val colorSpace = screenshot.colorSpace
                        val swBitmap = try {
                            val hwBmp = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                            val copy = hwBmp?.copy(Bitmap.Config.ARGB_8888, false)
                            hwBmp?.recycle()
                            copy
                        } catch (_: Exception) {
                            null
                        } finally {
                            try { hwBuffer.close() } catch (_: Exception) {}
                        }
                        if (swBitmap != null) {
                            lastCapturedBitmap = swBitmap
                            lastCaptureTimeMs = System.currentTimeMillis()
                        }
                        deferred.complete(swBitmap)
                    }

                    override fun onFailure(errorCode: Int) {
                        deferred.complete(null)
                    }
                }
            )
        } catch (_: Exception) {
            deferred.complete(null)
        }

        return withTimeoutOrNull(900L) { deferred.await() }
    }

    /**
     * Caută în arborele AccessibilityNodeInfo orice buton de meniu de joc / pornire / continuare / închidere pop-up.
     */
    fun findGameMenuNodeButton(snap: LiveScreenSnapshot = refreshScreenSnapshot()): Pair<ScreenUiElement, String>? {
        val playKeywords = listOf(
            "play", "start", "joacă", "joaca", "battle", "luptă", "lupta", "fight",
            "continue", "continuă", "continua", "tap to play", "tap to start",
            "next", "următorul", "retry", "reîncearcă", "again", "resume",
            "claim", "collect", "colectează", "ok", "accept", "confirm",
            "skip", "close", "închide", "inchide", "got it", "let's go", "go", "run", "race"
        )

        // Prioritizăm elementele care conțin cuvinte cheie de start/play
        for (kw in playKeywords) {
            val match = snap.elements.firstOrNull { el ->
                val t = el.text.lowercase()
                val d = el.contentDescription.lowercase()
                val v = el.viewId.lowercase()
                (t == kw || t.contains(kw) || d.contains(kw) || v.contains(kw)) &&
                    el.centerX in 20..(snap.screenWidth - 20) &&
                    el.centerY in 40..(snap.screenHeight - 40)
            }
            if (match != null) {
                val label = match.text.ifBlank { match.contentDescription.ifBlank { match.viewId.ifBlank { kw.uppercase() } } }
                return match to label
            }
        }
        return null
    }

    /**
     * Analizează vizual (Pixel Computer Vision) captura de ecran a jocului pentru:
     *  1. Detectarea meniului jocului și a butoanelor vizuale PLAY / START / BATTLE / CONTINUE / CLOSE („X”)
     *     chiar și în jocuri Unity/OpenGL care nu au noduri de text Android.
     *  2. Detectarea obstacolelor și a monedelor pe cele 3 culoare (Runner / Racing).
     *  3. Detectarea mutărilor valide pe grilă (Puzzle / Match-3).
     *  4. Detectarea țintelor / inamicilor pe ecran (RPG / Action / Shooter).
     */
    suspend fun analyzeLiveGameScreen(): GameVisualAnalysis {
        val (dispW, dispH) = getLiveDisplaySize()
        val isLand = dispW > dispH
        val bmp = captureLiveGameBitmap()

        if (bmp == null || bmp.width < 32 || bmp.height < 32) {
            return GameVisualAnalysis(
                width = dispW,
                height = dispH,
                isLandscape = isLand,
                phase = DetectedGamePhase.MENU_OR_DIALOG,
                frameDiffScore = 0f
            )
        }

        val bw = bmp.width
        val bh = bmp.height

        // 1. Calculăm semnătura de luminanță 12x12 pentru a măsura mișcarea pe ecran (Menu vs Gameplay)
        val sig = IntArray(144)
        var idx = 0
        for (gy in 0 until 12) {
            val py = ((gy + 0.5f) / 12f * bh).toInt().coerceIn(0, bh - 1)
            for (gx in 0 until 12) {
                val px = ((gx + 0.5f) / 12f * bw).toInt().coerceIn(0, bw - 1)
                val c = bmp.getPixel(px, py)
                val luma = (Color.red(c) * 30 + Color.green(c) * 59 + Color.blue(c) * 11) / 100
                sig[idx++] = luma
            }
        }

        val prevSig = previousFrameLumaSignature
        var diffSum = 0f
        if (prevSig != null && prevSig.size == sig.size) {
            for (i in sig.indices) {
                diffSum += abs(sig[i] - prevSig[i]) / 255f
            }
            diffSum /= sig.size.toFloat()
        } else {
            diffSum = 0.02f
        }
        previousFrameLumaSignature = sig

        // 2. Scanăm regiunile tipice de butoane de Meniu Joc (PLAY / START / BATTLE / CONTINUE)
        // În jocurile mobile, butoanele principale de acțiune au saturație ridicată (verde, galben/auriu,
        // portocaliu, cyan, albastru aprins sau roșu) și contrast intern ridicat (textul alb/negru de pe buton).
        data class CandidateZone(
            val name: String,
            val xMinFrac: Float,
            val xMaxFrac: Float,
            val yMinFrac: Float,
            val yMaxFrac: Float,
            val priorityWeight: Float
        )

        val candidateZones = if (isLand) {
            listOf(
                CandidateZone("Buton START / BATTLE (Dreapta-Jos - CODM/Brawl/PUBG)", 0.68f, 0.96f, 0.68f, 0.94f, 1.28f),
                CandidateZone("Buton START Lobby (Stânga-Sus - PUBG Mobile)", 0.04f, 0.26f, 0.06f, 0.24f, 1.24f),
                CandidateZone("Buton PLAY / START (Jos-Centru)", 0.32f, 0.68f, 0.66f, 0.92f, 1.25f),
                CandidateZone("Buton MULTIPLAYER / BR (Dreapta-Centru - Call of Duty)", 0.72f, 0.95f, 0.36f, 0.67f, 1.18f),
                CandidateZone("Buton MENIU CENTRAL / CONTINUE", 0.32f, 0.68f, 0.42f, 0.65f, 1.15f),
                CandidateZone("Buton STÂNGA-JOS / START MECI", 0.06f, 0.30f, 0.72f, 0.94f, 1.12f)
            )
        } else {
            listOf(
                CandidateZone("Buton PLAY / JOACĂ (Jos-Centru)", 0.22f, 0.78f, 0.68f, 0.89f, 1.30f),
                CandidateZone("Buton START / CONTINUE (Centru)", 0.22f, 0.78f, 0.45f, 0.66f, 1.20f),
                CandidateZone("Buton BATTLE / ACTION (Jos-Dreapta)", 0.58f, 0.93f, 0.72f, 0.91f, 1.10f)
            )
        }

        var bestZoneScore = 0f
        var bestButtonPoint: Pair<Float, Float>? = null
        var bestButtonLabel = ""

        val hsv = FloatArray(3)
        for (zone in candidateZones) {
            val x0 = (zone.xMinFrac * bw).toInt().coerceIn(0, bw - 2)
            val x1 = (zone.xMaxFrac * bw).toInt().coerceIn(x0 + 1, bw - 1)
            val y0 = (zone.yMinFrac * bh).toInt().coerceIn(0, bh - 2)
            val y1 = (zone.yMaxFrac * bh).toInt().coerceIn(y0 + 1, bh - 1)

            val stepX = ((x1 - x0) / 14).coerceAtLeast(2)
            val stepY = ((y1 - y0) / 8).coerceAtLeast(2)

            var vibrantCount = 0
            var edgeCount = 0
            var totalSamples = 0
            var weightedX = 0f
            var weightedY = 0f
            var weightTotal = 0f

            var py = y0
            while (py <= y1) {
                var px = x0
                var prevLuma = -1
                while (px <= x1) {
                    val c = bmp.getPixel(px, py)
                    val r = Color.red(c)
                    val g = Color.green(c)
                    val b = Color.blue(c)
                    Color.colorToHSV(c, hsv)
                    val sat = hsv[1]
                    val v = hsv[2]
                    val luma = (r * 30 + g * 59 + b * 11) / 100

                    totalSamples++
                    val isVibrantButtonPixel = (sat > 0.42f && v > 0.48f) || (v > 0.88f && sat < 0.18f)
                    val isTextEdge = prevLuma >= 0 && abs(luma - prevLuma) > 48

                    if (isVibrantButtonPixel) {
                        vibrantCount++
                        val w = sat + v
                        weightedX += px * w
                        weightedY += py * w
                        weightTotal += w
                    }
                    if (isTextEdge) {
                        edgeCount++
                    }
                    prevLuma = luma
                    px += stepX
                }
                py += stepY
            }

            if (totalSamples > 0) {
                val vibrantRatio = vibrantCount.toFloat() / totalSamples
                val edgeRatio = edgeCount.toFloat() / totalSamples
                // Un buton real de meniu are atât culoare saturată/luminoasă, cât și muchii de text în interior
                val score = (vibrantRatio * 0.65f + edgeRatio * 0.85f) * zone.priorityWeight
                if (vibrantRatio > 0.22f && edgeRatio > 0.08f && score > bestZoneScore) {
                    bestZoneScore = score
                    val cxBmp = if (weightTotal > 0f) weightedX / weightTotal else (x0 + x1) / 2f
                    val cyBmp = if (weightTotal > 0f) weightedY / weightTotal else (y0 + y1) / 2f
                    // Convertim din coordonatele bitmap-ului în coordonatele reale ale ecranului
                    val screenX = (cxBmp / bw.toFloat()) * dispW
                    val screenY = (cyBmp / bh.toFloat()) * dispH
                    bestButtonPoint = screenX to screenY
                    bestButtonLabel = zone.name
                }
            }
        }

        // 3. Analizăm cele 3 culoare din zona de gameplay (pentru Runner / Arcade / Racing)
        val laneHazards = FloatArray(3)
        val laneCoins = BooleanArray(3)
        val scanY0 = (bh * 0.34f).toInt().coerceIn(0, bh - 2)
        val scanY1 = (bh * 0.68f).toInt().coerceIn(scanY0 + 1, bh - 1)

        for (lane in 0..2) {
            val lx0 = ((0.12f + lane * 0.26f) * bw).toInt().coerceIn(0, bw - 2)
            val lx1 = ((0.12f + (lane + 1) * 0.26f) * bw).toInt().coerceIn(lx0 + 1, bw - 1)
            val sx = ((lx1 - lx0) / 8).coerceAtLeast(2)
            val sy = ((scanY1 - scanY0) / 10).coerceAtLeast(2)

            var edgeHits = 0
            var goldHits = 0
            var samples = 0
            var py = scanY0
            while (py <= scanY1) {
                var px = lx0
                var prevL = -1
                while (px <= lx1) {
                    val c = bmp.getPixel(px, py)
                    val r = Color.red(c)
                    val g = Color.green(c)
                    val b = Color.blue(c)
                    val l = (r * 30 + g * 59 + b * 11) / 100
                    samples++
                    if (prevL >= 0 && abs(l - prevL) > 42) edgeHits++
                    if (r > 205 && g in 155..245 && b < 95) goldHits++
                    prevL = l
                    px += sx
                }
                py += sy
            }
            laneHazards[lane] = if (samples > 0) edgeHits.toFloat() / samples else 0f
            laneCoins[lane] = goldHits >= 3
        }

        val recommendedLane = (0..2).minByOrNull { lane ->
            laneHazards[lane] - (if (laneCoins[lane]) 0.12f else 0f)
        } ?: 1

        // 4. Analizăm o grilă 6x6 în centru pentru jocuri Puzzle / Match-3 (ex: Candy Crush)
        val gridColors = Array(6) { IntArray(6) }
        val gx0 = dispW * 0.14f
        val gxStep = (dispW * 0.72f) / 5f
        val gy0 = dispH * 0.28f
        val gyStep = (dispH * 0.44f) / 5f

        for (r in 0 until 6) {
            for (col in 0 until 6) {
                val bx = (((gx0 + col * gxStep) / dispW) * bw).toInt().coerceIn(0, bw - 1)
                val by = (((gy0 + r * gyStep) / dispH) * bh).toInt().coerceIn(0, bh - 1)
                val p = bmp.getPixel(bx, by)
                val red = Color.red(p)
                val green = Color.green(p)
                val blue = Color.blue(p)
                gridColors[r][col] = when {
                    red > 180 && green < 100 && blue < 100 -> 1 // Roșu
                    red > 190 && green > 160 && blue < 90 -> 2  // Galben/Auriu
                    green > 160 && red < 120 -> 3               // Verde
                    blue > 170 && red < 120 -> 4                // Albastru
                    red > 160 && blue > 160 -> 5                // Mov
                    else -> 6                                   // Portocaliu/Special
                }
            }
        }

        var puzzleSwap: FloatArray? = null
        outer@ for (r in 0 until 5) {
            for (c in 0 until 5) {
                if (c + 2 < 6 && gridColors[r][c] == gridColors[r][c + 1]) {
                    val targetColor = gridColors[r][c]
                    if (r + 1 < 6 && gridColors[r + 1][c + 2] == targetColor) {
                        puzzleSwap = floatArrayOf(
                            gx0 + (c + 2) * gxStep, gy0 + (r + 1) * gyStep,
                            gx0 + (c + 2) * gxStep, gy0 + r * gyStep
                        )
                        break@outer
                    }
                }
                if (r + 2 < 6 && gridColors[r][c] == gridColors[r + 1][c]) {
                    val targetColor = gridColors[r][c]
                    if (c + 1 < 6 && gridColors[r + 2][c + 1] == targetColor) {
                        puzzleSwap = floatArrayOf(
                            gx0 + (c + 1) * gxStep, gy0 + (r + 2) * gyStep,
                            gx0 + c * gxStep, gy0 + (r + 2) * gyStep
                        )
                        break@outer
                    }
                }
            }
        }

        // 5. Analizor 3D Crosshair & Țintă Inamic (PUBG Mobile / Call of Duty Mobile / Free Fire)
        // Scanăm câmpul vizual central (FOV: x = 28%..72%, y = 24%..66%) după indicatori roșii/portocalii
        // de inamic (nametag/healthbar/marker CODM & PUBG) sau siluete cu contrast ridicat lângă țintă.
        var enemySumX = 0f
        var enemySumY = 0f
        var enemyWeight = 0f
        var crosshairHits = 0

        val fovX0 = (bw * 0.28f).toInt().coerceIn(0, bw - 2)
        val fovX1 = (bw * 0.72f).toInt().coerceIn(fovX0 + 1, bw - 1)
        val fovY0 = (bh * 0.24f).toInt().coerceIn(0, bh - 2)
        val fovY1 = (bh * 0.66f).toInt().coerceIn(fovY0 + 1, bh - 1)
        val fovStepX = ((fovX1 - fovX0) / 16).coerceAtLeast(2)
        val fovStepY = ((fovY1 - fovY0) / 12).coerceAtLeast(2)

        var fy = fovY0
        while (fy <= fovY1) {
            var fx = fovX0
            var prevL = -1
            while (fx <= fovX1) {
                val c = bmp.getPixel(fx, fy)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val l = (r * 30 + g * 59 + b * 11) / 100

                // Indicator roșu/portocaliu de inamic (Call of Duty Mobile / PUBG hit/marker)
                val isRedEnemyMarker = (r > 185 && g < 78 && b < 78) || (r > 215 && g in 75..140 && b < 60)
                // Siluetă cu contrast puternic în apropierea centrului țintei
                val isCenterSilhouette = prevL >= 0 && abs(l - prevL) > 62 &&
                    fx in (bw * 0.38f).toInt()..(bw * 0.62f).toInt() &&
                    fy in (bh * 0.34f).toInt()..(bh * 0.58f).toInt()

                if (isRedEnemyMarker || isCenterSilhouette) {
                    val w = if (isRedEnemyMarker) 3.0f else 1.0f
                    enemySumX += fx * w
                    enemySumY += fy * w
                    enemyWeight += w
                    if (fx in (bw * 0.42f).toInt()..(bw * 0.58f).toInt() &&
                        fy in (bh * 0.36f).toInt()..(bh * 0.58f).toInt()
                    ) {
                        crosshairHits++
                    }
                }
                prevL = l
                fx += fovStepX
            }
            fy += fovStepY
        }

        val detectedEnemyPoint: Pair<Float, Float>? = if (enemyWeight >= 3.0f) {
            val ex = ((enemySumX / enemyWeight) / bw.toFloat()) * dispW
            val ey = ((enemySumY / enemyWeight) / bh.toFloat()) * dispH
            ex to ey
        } else {
            null
        }
        val targetInCrosshair = crosshairHits >= 2

        val detectedPhase = when {
            diffScoreIsStaticMenu(diffSum, bestZoneScore) -> DetectedGamePhase.MENU_OR_DIALOG
            else -> DetectedGamePhase.ACTIVE_GAMEPLAY
        }

        // 6. Rulăm analizorul complet MediaProjection & AI Vision (Bare de Viață, Butoane UI, Stare Joc, Payload AI Vision)
        val mpVision = MediaProjectionVisionEngine.analyzeGameFrameForAiVision(
            bitmap = bmp,
            screenWidth = dispW,
            screenHeight = dispH
        )
        val healBtn = mpVision.detectedButtons.firstOrNull { it.category == GameUiButtonCategory.HEAL_OR_COVER_BUTTON }
        val closeBtn = mpVision.detectedButtons.firstOrNull { it.category == GameUiButtonCategory.CLOSE_POPUP_X_BUTTON }

        return GameVisualAnalysis(
            width = dispW,
            height = dispH,
            isLandscape = isLand,
            phase = detectedPhase,
            frameDiffScore = diffSum,
            detectedMenuButton = bestButtonPoint ?: mpVision.recommendedTapTarget,
            menuButtonLabel = bestButtonLabel.ifBlank { mpVision.recommendedActionLabel },
            laneHazards = laneHazards,
            laneHasCoin = laneCoins,
            recommendedSafeLane = recommendedLane,
            puzzleSwapCoordinates = puzzleSwap,
            enemyTargetPoint = detectedEnemyPoint,
            hasTargetInCrosshair = targetInCrosshair,
            playerHpPercent = mpVision.healthBars.playerHpPercent,
            enemyHpPercent = mpVision.healthBars.enemyOrBossHpPercent,
            secondaryBarPercent = mpVision.healthBars.secondaryBarPercent,
            isLowHealthCritical = mpVision.healthBars.isLowHealthCritical,
            visionGameState = mpVision.gameState,
            detectedUiButtons = mpVision.detectedButtons,
            healButtonPoint = healBtn?.let { it.centerX to it.centerY },
            closePopupPoint = closeBtn?.let { it.centerX to it.centerY },
            aiVisionDirective = mpVision.aiVisionDirective
        )
    }

    private fun diffScoreIsStaticMenu(diffSum: Float, buttonScore: Float): Boolean {
        return (diffSum < 0.045f && buttonScore > 0.35f) || diffSum < 0.018f
    }

    // ── Gesturi Reale Calibrate pentru Unity / Unreal / OpenGL și UI Android ──
    fun performTap(x: Float, y: Float, durationMs: Long = 105L): Boolean {
        return try {
            val (w, h) = getLiveDisplaySize()
            val safeX = x.coerceIn(12f, (w - 12).toFloat())
            val safeY = y.coerceIn(12f, (h - 12).toFloat())
            // Adăugăm micro-segment (1.5px) și durată ~105ms pentru ca motoarele Unity/OpenGL
            // (care citesc touch-ul la 30-60 FPS) să înregistreze garantat ACTION_DOWN + ACTION_UP!
            val path = Path().apply {
                moveTo(safeX, safeY)
                lineTo(safeX + 1.5f, safeY + 1.5f)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(65L, 1000L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }
    }

    fun performSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 190L
    ): Boolean {
        return try {
            val (w, h) = getLiveDisplaySize()
            val sx = startX.coerceIn(12f, (w - 12).toFloat())
            val sy = startY.coerceIn(12f, (h - 12).toFloat())
            val ex = endX.coerceIn(12f, (w - 12).toFloat())
            val ey = endY.coerceIn(12f, (h - 12).toFloat())
            val path = Path().apply {
                moveTo(sx, sy)
                lineTo(ex, ey)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(70L, 1500L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Execută simultan mișcarea joystick-ului virtual (mâna stângă) și apăsarea pe atac/abilitate (mâna dreaptă)
     * pentru jocuri RPG, Brawl Stars, PUBG, Free Fire, Roblox, Mobile Legends etc.
     */
    fun performDualThumbAction(
        joyStartX: Float,
        joyStartY: Float,
        joyEndX: Float,
        joyEndY: Float,
        attackX: Float,
        attackY: Float,
        durationMs: Long = 320L
    ): Boolean {
        return try {
            val (w, h) = getLiveDisplaySize()
            val jx1 = joyStartX.coerceIn(20f, (w - 20).toFloat())
            val jy1 = joyStartY.coerceIn(20f, (h - 20).toFloat())
            val jx2 = joyEndX.coerceIn(20f, (w - 20).toFloat())
            val jy2 = joyEndY.coerceIn(20f, (h - 20).toFloat())
            val ax = attackX.coerceIn(20f, (w - 20).toFloat())
            val ay = attackY.coerceIn(20f, (h - 20).toFloat())

            val joyPath = Path().apply {
                moveTo(jx1, jy1)
                lineTo(jx2, jy2)
            }
            val attackPath = Path().apply {
                moveTo(ax, ay)
                lineTo(ax + 1.5f, ay + 1.5f)
            }

            val joyStroke = GestureDescription.StrokeDescription(joyPath, 0L, durationMs.coerceIn(150L, 900L))
            val attackStroke = GestureDescription.StrokeDescription(attackPath, 60L, 110L)

            val gesture = GestureDescription.Builder()
                .addStroke(joyStroke)
                .addStroke(attackStroke)
                .build()
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }
    }

    // ── Click pe un buton sau element care contine textul cautat ──
    fun clickNodeMatching(vararg keywords: String): Boolean {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return false

        val terms = keywords.map { it.trim().lowercase() }.filter { it.isNotBlank() }
        if (terms.isEmpty()) return false
        return findAndClick(root, terms)
    }

    private fun findAndClick(node: AccessibilityNodeInfo?, keywords: List<String>): Boolean {
        if (node == null || node.isPassword || !node.isVisibleToUser) return false
        val txt = node.text?.toString()?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val viewId = node.viewIdResourceName?.lowercase() ?: ""

        if (keywords.any { kw -> txt.contains(kw) || desc.contains(kw) || viewId.contains(kw) }) {
            if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            var parent = node.parent
            while (parent != null) {
                if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                parent = parent.parent
            }
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() > 0 && rect.height() > 0) {
                return performTap(rect.centerX().toFloat(), rect.centerY().toFloat(), 110L)
            }
        }

        for (i in 0 until node.childCount) {
            val child = try {
                node.getChild(i)
            } catch (_: Exception) {
                null
            }
            if (findAndClick(child, keywords)) return true
        }
        return false
    }

    // ── Introducere text intr-un camp editabil ────────────────────
    fun inputTextInFocusedOrFirstEditable(text: String): Boolean {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return false
        return findAndSetText(root, text)
    }

    private fun findAndSetText(node: AccessibilityNodeInfo?, text: String): Boolean {
        if (node == null) return false
        if (node.isEditable && node.isFocused && !node.isPassword && node.isVisibleToUser) {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                return true
            }
        }
        for (i in 0 until node.childCount) {
            val child = try {
                node.getChild(i)
            } catch (_: Exception) {
                null
            }
            if (findAndSetText(child, text)) return true
        }
        return false
    }
}

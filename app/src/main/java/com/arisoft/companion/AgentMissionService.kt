package com.arisoft.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.arisoft.companion.engines.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** Explicitly started mission runner; no automatic replay after process death. */
class AgentMissionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    companion object {
        private val _active = kotlinx.coroutines.flow.MutableStateFlow(false)
        val active: kotlinx.coroutines.flow.StateFlow<Boolean> = _active
        private val _checkpoint = kotlinx.coroutines.flow.MutableStateFlow<AgentTask?>(null)
        val checkpoint: kotlinx.coroutines.flow.StateFlow<AgentTask?> = _checkpoint
    }
    private var mission: Job? = null
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP_MISSION") {
            if (mission?.isActive == true) mission?.cancel() else stopSelf(startId)
            return START_NOT_STICKY
        }
        if (mission?.isActive == true) return START_NOT_STICKY
        val goal = intent?.getStringExtra("goal")?.trim().orEmpty()
        if (goal.isBlank()) { stopSelf(startId); return START_NOT_STICKY }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("agent_mission", "Agent missions", NotificationManager.IMPORTANCE_LOW))
        startForeground(7812, Notification.Builder(this, "agent_mission")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("AriSoft agent")
            .setContentText("Mission running").setOngoing(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Stop",
                android.app.PendingIntent.getService(this, 7813, Intent(this, AgentMissionService::class.java).setAction("STOP_MISSION"),
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)).build())
            .build())
        _checkpoint.value = null
        _active.value = true
        mission = scope.launch {
            var task = AgentTask(goal = goal, status = TaskStatus.THINKING)
            try {
            val repo = AriSoftRepository(application)
            val mistral = MistralApiService()
            val anthropic = AnthropicApiService()
            val offline = OfflineLlmEngine.shared(application)
            val engine = AutonomousAgentEngine(mistral, anthropic) { prompt, system ->
                offline.generateForAgent(prompt, system)
            }
            suspend fun checkpoint() {
                repo.saveAgentTask(task)
                _checkpoint.value = task
            }
            try {
                if (goal.equals("/resume", true)) {
                    val prior = repo.loadAgentTasks().firstOrNull { it.status in setOf(TaskStatus.FAILED, TaskStatus.THINKING, TaskStatus.EXECUTING) }
                        ?: error("No interrupted mission")
                    task = prior.copy(status = TaskStatus.THINKING, finalResult = "")
                }
                checkpoint()
                if (intent?.getBooleanExtra("local", false) == true) {
                    offline.initModel()
                    check(offline.isLoaded.value) { "Selected local model could not be loaded" }
                }
                val result = engine.executeTask(goal = task.goal, previousSteps = task.steps, memories = repo.memoriesFlow.first(),
                    preferClaude = intent?.getBooleanExtra("claude", false) == true,
                    preferLocalLlm = intent?.getBooleanExtra("local", false) == true,
                    systemPrompt = intent?.getStringExtra("system") ?: "Execute the user mission and report observed results accurately.",
                    mediaEngine = MediaGenerationEngine(mistral, cacheDir, application),
                    codeEngine = CodeCompilerEngine(mistral, anthropic, cacheDir),
                    osEngine = OsOrchestratorEngine(application),
                    onStepUpdate = { step ->
                        task = task.copy(steps = task.steps + step, status = TaskStatus.EXECUTING)
                        checkpoint()
                    }, onMemoryCreated = { repo.addMemory(it) },
                    onMediaCreated = { media ->
                        val existing = repo.generatedMediaFlow.first()
                        repo.saveGeneratedMedia(listOf(media) + existing.filterNot { it.id == media.id })
                    })
                task = result.copy(id = task.id, createdAt = task.createdAt)
                checkpoint()
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    task = task.copy(status = TaskStatus.FAILED, finalResult = "Mission interrupted; prior effects may persist.")
                    checkpoint()
                }
                throw e
            } catch (e: Exception) {
                task = task.copy(status = TaskStatus.FAILED, finalResult = "Mission failed: ${e.message}")
                checkpoint()
            }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                _checkpoint.value = task.copy(status = TaskStatus.FAILED, finalResult = "Mission infrastructure failed: ${e.message}")
            } finally {
                // The application owns the shared runtime; the UI may still use it.
                _active.value = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        mission?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }
    override fun onDestroy() { _active.value = false; scope.cancel(); super.onDestroy() }
}

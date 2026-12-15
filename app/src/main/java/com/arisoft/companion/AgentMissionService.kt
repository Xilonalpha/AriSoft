package com.arisoft.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.arisoft.companion.engines.*
import kotlinx.coroutines.*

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
        if (mission?.isActive == true) return START_NOT_STICKY
        val goal = intent?.getStringExtra("goal")?.trim().orEmpty()
        if (goal.isBlank()) { stopSelf(startId); return START_NOT_STICKY }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("agent_mission", "Agent missions", NotificationManager.IMPORTANCE_LOW))
        startForeground(7812, Notification.Builder(this, "agent_mission")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("AriSoft agent")
            .setContentText("Mission running").setOngoing(true).build())
        _active.value = true
        mission = scope.launch {
            val repo = AriSoftRepository(application)
            val mistral = MistralApiService()
            val anthropic = AnthropicApiService()
            val offline = OfflineLlmEngine(application)
            val engine = AutonomousAgentEngine(mistral, anthropic) { prompt, system ->
                offline.generateOffline(prompt = prompt, systemPrompt = system)
            }
            var task = AgentTask(goal = goal, status = TaskStatus.THINKING)
            try {
                repo.saveAgentTask(task)
                _checkpoint.value = task
                val result = engine.executeTask(goal = goal, memories = emptyList(),
                    systemPrompt = "Execute the user mission and report observed results accurately.",
                    codeEngine = CodeCompilerEngine(mistral, anthropic, cacheDir),
                    osEngine = OsOrchestratorEngine(application),
                    onStepUpdate = { step ->
                        task = task.copy(steps = task.steps + step, status = TaskStatus.EXECUTING)
                        repo.saveAgentTask(task)
                    }, onMemoryCreated = {})
                task = result.copy(id = task.id, createdAt = task.createdAt)
                repo.saveAgentTask(task)
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    repo.saveAgentTask(task.copy(status = TaskStatus.FAILED, finalResult = "Mission interrupted; prior effects may persist."))
                }
                throw e
            } catch (e: Exception) {
                repo.saveAgentTask(task.copy(status = TaskStatus.FAILED, finalResult = "Mission failed: ${e.message}"))
            } finally {
                _active.value = false
                offline.release()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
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

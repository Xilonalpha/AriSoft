package com.arisoft.companion.mesh

import android.content.Context
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.SimpleDateFormat
import java.util.*

// ══════════════════════════════════════════════════════════════════════════════
// FAZA 5 — ORCHESTRATORUL SUPREM SWARM MESH (INTEGRARE FAZE 1 -> 4 + BLE)
// ══════════════════════════════════════════════════════════════════════════════

class SwarmMeshManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val profiler = HardwareCapabilityProfiler(context)
    val discoveryService = WifiDirectDiscoveryService(context, profiler)
    val cryptoManager = SwarmCryptoManager()
    val loadBalancer = SwarmLoadBalancer()
    val stageExecutor = LocalTransformerStageExecutor()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _localCapability = MutableStateFlow(profiler.snapshotLocalCapability())
    val localCapability: StateFlow<PeerCapability> = _localCapability.asStateFlow()

    private val _currentPlan = MutableStateFlow<DistributedExecutionPlan?>(null)
    val currentPlan: StateFlow<DistributedExecutionPlan?> = _currentPlan.asStateFlow()

    private val _pipelineStatus = MutableStateFlow("Roi inactiv — apasă 'Pornește Roiul' pentru a uni telefoanele.")
    val pipelineStatus: StateFlow<String> = _pipelineStatus.asStateFlow()

    private val _lastInferenceMetrics = MutableStateFlow<SwarmInferenceMetrics?>(null)
    val lastInferenceMetrics: StateFlow<SwarmInferenceMetrics?> = _lastInferenceMetrics.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    lateinit var tcpTransport: SwarmTcpTransport
        private set

    lateinit var pipelineCoordinator: PipelineParallelCoordinator
        private set

    private var heartbeatJob: Job? = null

    init {
        tcpTransport = SwarmTcpTransport(
            localPort = 8988,
            crypto = cryptoManager,
            onPacketReceived = ::handleIncomingSwarmPacket,
            onLog = ::appendLog
        )

        pipelineCoordinator = PipelineParallelCoordinator(
            localNodeId = profiler.localNodeId,
            stageExecutor = stageExecutor,
            tcpTransport = tcpTransport,
            loadBalancer = loadBalancer,
            onProgress = { status ->
                _pipelineStatus.value = status
                appendLog(status)
            }
        )
    }

    fun startSwarm() {
        if (_isRunning.value) return
        _isRunning.value = true

        try {
            discoveryService.initialize()
            appendLog("Doar descoperire noduri; transportul TCP este dezactivat până la autentificare.")
            discoveryService.broadcastLocalCapabilities()
            discoveryService.startDiscovery(::appendLog)
        } catch (e: Exception) {
            _isRunning.value = false
            _pipelineStatus.value = "Descoperire indisponibilă: ${e.message}"
            appendLog(_pipelineStatus.value)
            return
        }

        heartbeatJob = scope.launch {
            while (isActive) {
                try {
                    _localCapability.value = profiler.snapshotLocalCapability()
                    discoveryService.broadcastLocalCapabilities()
                    discoveryService.removeStalePeers(45_000L)
                    recomputeExecutionPlan()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _currentPlan.value = null
                    val status = "Actualizare Swarm eșuată: ${e.message}"
                    if (_pipelineStatus.value != status) {
                        _pipelineStatus.value = status
                        appendLog(status)
                    }
                }
                delay(5000L)
            }
        }

        appendLog("Descoperirea nodurilor a pornit (fără inferență distribuită). Nod local: ${_localCapability.value.deviceName} (Scor=${"%.2f".format(_localCapability.value.computeScore())})")
        recomputeExecutionPlan()
    }

    fun stopSwarm() {
        heartbeatJob?.cancel()
        tcpTransport.stopServer()
        _isRunning.value = false
        _currentPlan.value = null
        _lastInferenceMetrics.value = null
        _pipelineStatus.value = "Roi oprit."
        appendLog("Roiul AriSoft a fost oprit.")
    }

    // ── Simulare nod virtual pentru testare pe un singur dispozitiv ──
    fun addSimulatedPeerNode() {
        appendLog("Nodurile virtuale sunt dezactivate; conectează un dispozitiv real.")
    }

    fun getAllClusterNodes(): List<PeerCapability> {
        val remote = discoveryService.discoveredPeers.value.values.toList()
        return listOf(_localCapability.value) + remote.filterNot { it.nodeId == profiler.localNodeId }
    }

    fun recomputeExecutionPlan(
        modelName: String = "Llama-3.2-3B-Swarm",
        totalLayers: Int = 32,
        hiddenDim: Int = 512,
        ramPerLayerMb: Long = 64L
    ): DistributedExecutionPlan? {
        _currentPlan.value = null
        if (!_isRunning.value) return null
        val nodes = getAllClusterNodes()
        val plan = try {
            loadBalancer.createExecutionPlan(
                sessionId = UUID.randomUUID().toString().take(8),
                modelName = modelName,
                totalLayers = totalLayers,
                hiddenDim = hiddenDim,
                ramPerLayerMb = ramPerLayerMb,
                allNodes = nodes
            )
        } catch (e: IllegalArgumentException) {
            val status = "Descoperire activă; plan indisponibil: ${e.message}"
            if (_isRunning.value && _pipelineStatus.value != status) {
                _pipelineStatus.value = status
                appendLog(status)
            }
            return null
        }
        if (_isRunning.value) {
            _pipelineStatus.value = "Plan estimativ posibil; transport și inferență indisponibile."
        }
        return plan
    }

    fun executeDistributedPrompt(
        prompt: String,
        maxTokens: Int = 18,
        onComplete: (SwarmInferenceMetrics) -> Unit = {}
    ) {
        scope.launch {
            _lastInferenceMetrics.value = null
            _pipelineStatus.value = "Inferență distribuită indisponibilă: lipsesc ponderile și runtime-ul real"
            appendLog(_pipelineStatus.value)

        }
    }

    private suspend fun handleIncomingSwarmPacket(header: SwarmPacketHeader, payload: ByteArray) {
        when (header.type) {
            PacketType.HANDSHAKE_PUBKEY -> {
                appendLog("🔑 Cheie publică ECDH primită de la nodul ${header.senderNodeId}")
            }

            PacketType.CAPABILITY_HEARTBEAT -> {
                val cap = discoveryService.decodeCapabilityJson(payload.decodeToString())
                discoveryService.updatePeerFromNetwork(cap)
                recomputeExecutionPlan()
            }

            PacketType.TENSOR_FORWARD -> {
                appendLog("Tensor refuzat: runtime și ponderi reale indisponibile.")
                val peer = discoveryService.discoveredPeers.value[header.senderNodeId] ?: return
                tcpTransport.sendPacket(
                    targetIp = peer.ipAddress,
                    targetPort = peer.port,
                    header = header.copy(type = PacketType.PIPELINE_ABORT, senderNodeId = profiler.localNodeId, targetNodeId = header.senderNodeId),
                    rawPayload = "Runtime indisponibil".encodeToByteArray()
                )
            }

            PacketType.TENSOR_RESULT -> {
                appendLog("Rezultat tensor ignorat: inferența distribuită nu este disponibilă.")
            }

            PacketType.PIPELINE_ABORT -> {
                appendLog("⚠️ Sesiunea ${header.sessionId} a fost anulată de nodul ${header.senderNodeId}")
            }

            PacketType.CHAT_MESSAGE -> {
                appendLog("💬 [${header.senderNodeId}]: ${payload.decodeToString()}")
            }
        }
    }

    private fun appendLog(msg: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _logs.update { (it + "[$ts] $msg").takeLast(80) }
    }
}

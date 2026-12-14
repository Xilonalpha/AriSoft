package com.arisoft.companion.mesh

import android.content.Context
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.random.Random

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

        discoveryService.initialize()
        tcpTransport.startServer()
        discoveryService.broadcastLocalCapabilities()
        discoveryService.startDiscovery(::appendLog)

        heartbeatJob = scope.launch {
            while (isActive) {
                val localSnap = profiler.snapshotLocalCapability()
                _localCapability.value = localSnap
                discoveryService.broadcastLocalCapabilities()
                discoveryService.removeStalePeers(45_000L)
                recomputeExecutionPlan()
                delay(5000L)
            }
        }

        appendLog("Roiul AriSoft a pornit. Nod local: ${_localCapability.value.deviceName} (Scor=${"%.2f".format(_localCapability.value.computeScore())})")
        recomputeExecutionPlan()
    }

    fun stopSwarm() {
        heartbeatJob?.cancel()
        tcpTransport.stopServer()
        _isRunning.value = false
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
    ): DistributedExecutionPlan {
        val nodes = getAllClusterNodes()
        val plan = loadBalancer.createExecutionPlan(
            sessionId = UUID.randomUUID().toString().take(8),
            modelName = modelName,
            totalLayers = totalLayers,
            hiddenDim = hiddenDim,
            ramPerLayerMb = ramPerLayerMb,
            allNodes = nodes
        )
        _currentPlan.value = plan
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
                appendLog("⚡ [Worker] Procesez straturile ${header.layerFrom}..${header.layerTo} pentru sesiunea ${header.sessionId}")
                val inputTensor = TensorSerializer.bytesToFloatArray(payload)
                val outputTensor = stageExecutor.executeAssignedLayers(
                    inputActivation = inputTensor,
                    startLayer = header.layerFrom,
                    endLayer = header.layerTo
                )

                val peerIp = discoveryService.discoveredPeers.value[header.senderNodeId]?.ipAddress ?: return
                val peerPort = discoveryService.discoveredPeers.value[header.senderNodeId]?.port ?: 8988

                val replyHeader = SwarmPacketHeader(
                    packetId = header.packetId,
                    type = PacketType.TENSOR_RESULT,
                    senderNodeId = profiler.localNodeId,
                    targetNodeId = header.senderNodeId,
                    sessionId = header.sessionId,
                    layerFrom = header.layerFrom,
                    layerTo = header.layerTo,
                    tensorShape = header.tensorShape
                )

                tcpTransport.sendPacket(
                    targetIp = peerIp,
                    targetPort = peerPort,
                    header = replyHeader,
                    rawPayload = TensorSerializer.floatArrayToBytes(outputTensor)
                )
            }

            PacketType.TENSOR_RESULT -> {
                pipelineCoordinator.onRemoteStageResultReceived(header.packetId, payload)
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

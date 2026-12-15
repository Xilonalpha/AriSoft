package com.arisoft.companion.mesh

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

// ══════════════════════════════════════════════════════════════════════════════
// FAZA 3 — ALGORITMUL DE LOAD BALANCING SI TASK SCHEDULING DINAMIC
// ══════════════════════════════════════════════════════════════════════════════

@Serializable
data class LayerAssignment(
    val nodeId: String,
    val deviceName: String,
    val ipAddress: String,
    val port: Int,
    val startLayer: Int,
    val endLayer: Int,
    val normalizedWeight: Double,
    val estimatedVramMb: Long
) {
    val layerCount: Int get() = (endLayer - startLayer + 1).coerceAtLeast(0)
}

@Serializable
data class DistributedExecutionPlan(
    val sessionId: String,
    val modelName: String,
    val totalLayers: Int,
    val hiddenDim: Int,
    val stages: List<LayerAssignment>,
    val createdAt: Long = System.currentTimeMillis()
)

class SwarmLoadBalancer {

    fun createExecutionPlan(
        sessionId: String,
        modelName: String,
        totalLayers: Int,
        hiddenDim: Int,
        ramPerLayerMb: Long,
        allNodes: List<PeerCapability>
    ): DistributedExecutionPlan {
        require(totalLayers > 0 && hiddenDim > 0 && ramPerLayerMb > 0)
        val activeNodes = allNodes.distinctBy { it.nodeId }.filter { node ->
            node.status == NodeStatus.IDLE && node.availableRamMb >= ramPerLayerMb
        }.sortedByDescending { it.computeScore() }
        val capacities = activeNodes.map { (it.availableRamMb / ramPerLayerMb).coerceAtMost(totalLayers.toLong()).toInt() }
        require(capacities.sumOf { it.toLong() } >= totalLayers.toLong()) { "RAM declarată insuficientă pentru plan" }
        val scores = activeNodes.map { it.computeScore().coerceAtLeast(0.01) }
        val totalScore = scores.sum()
        val weights = scores.map { it / totalScore }
        val rawLayerCounts = MutableList(activeNodes.size) { 0 }
        repeat(totalLayers) {
            val idx = activeNodes.indices.filter { rawLayerCounts[it] < capacities[it] }
                .maxByOrNull { weights[it] / (rawLayerCounts[it] + 1) }
                ?: error("Capacitate insuficientă")
            rawLayerCounts[idx]++
        }

        val stages = mutableListOf<LayerAssignment>()
        var cursor = 0
        activeNodes.forEachIndexed { idx, node ->
            val count = rawLayerCounts[idx]
            if (count > 0 && cursor < totalLayers) {
                val start = cursor
                val end = (cursor + count - 1).coerceAtMost(totalLayers - 1)
                stages.add(
                    LayerAssignment(
                        nodeId = node.nodeId,
                        deviceName = node.deviceName,
                        ipAddress = node.ipAddress,
                        port = node.port,
                        startLayer = start,
                        endLayer = end,
                        normalizedWeight = count.toDouble() / totalLayers,
                        estimatedVramMb = count * ramPerLayerMb
                    )
                )
                cursor = end + 1
            }
        }

        return DistributedExecutionPlan(
            sessionId = sessionId,
            modelName = modelName,
            totalLayers = totalLayers,
            hiddenDim = hiddenDim,
            stages = stages
        )
    }

    fun rebalanceAfterFailure(
        failedNodeId: String,
        currentPlan: DistributedExecutionPlan,
        remainingNodes: List<PeerCapability>,
        ramPerLayerMb: Long = 80L
    ): DistributedExecutionPlan {
        val healthy = remainingNodes.filterNot { it.nodeId == failedNodeId }
        return createExecutionPlan(
            sessionId = currentPlan.sessionId,
            modelName = currentPlan.modelName,
            totalLayers = currentPlan.totalLayers,
            hiddenDim = currentPlan.hiddenDim,
            ramPerLayerMb = ramPerLayerMb,
            allNodes = healthy
        )
    }
}

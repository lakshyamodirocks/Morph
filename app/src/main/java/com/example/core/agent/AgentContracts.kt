package com.example.core.agent

import com.example.core.capability.CapabilityId
import java.util.UUID

/**
 * Roles for specialist agents within the Blank AI Host fleet.
 */
enum class AgentRole {
    DIRECTOR,
    ARCHITECT,
    SPECIALIST,
    IMPLEMENTATION,
    CRITIC_QA
}

/**
 * Task specification submitted to an agent.
 */
data class AgentTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String,
    val targetRole: AgentRole,
    val parameters: Map<String, Any?> = emptyMap(),
    val requiredCapabilities: List<CapabilityId> = emptyList()
)

/**
 * Outcome evaluation returned from an agent contract.
 */
data class AgentTaskResult(
    val taskId: String,
    val agentId: String,
    val success: Boolean,
    val summary: String,
    val generatedOperations: List<String> = emptyList(),
    val critiqueFeedback: String? = null
)

/**
 * Formal contract for an agent within the host fleet.
 */
interface AgentContract {
    val id: String
    val name: String
    val role: AgentRole
    val description: String
    val allowedCapabilities: Set<CapabilityId>

    suspend fun evaluate(task: AgentTask): Float // 0.0 to 1.0 confidence/fit
    suspend fun plan(task: AgentTask): List<String> // Step descriptions
    suspend fun execute(task: AgentTask): AgentTaskResult
}

/**
 * Registry and delegation coordinator for the agent fleet.
 */
interface AgentFleetManager {
    fun registerAgent(agent: AgentContract)
    fun unregisterAgent(agentId: String)
    fun getAgentsForRole(role: AgentRole): List<AgentContract>
    fun listAllAgents(): List<AgentContract>
}

class DefaultAgentFleetManager : AgentFleetManager {
    private val agents = mutableMapOf<String, AgentContract>()

    override fun registerAgent(agent: AgentContract) {
        agents[agent.id] = agent
    }

    override fun unregisterAgent(agentId: String) {
        agents.remove(agentId)
    }

    override fun getAgentsForRole(role: AgentRole): List<AgentContract> {
        return agents.values.filter { it.role == role }
    }

    override fun listAllAgents(): List<AgentContract> = agents.values.toList()
}

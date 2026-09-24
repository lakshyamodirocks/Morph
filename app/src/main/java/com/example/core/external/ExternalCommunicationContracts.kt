package com.example.core.external

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Lifecycle execution states for an external task envelope.
 */
enum class ExternalTaskStatus {
    ACCEPTED,
    RUNNING,
    WAITING,
    WAITING_FOR_AUTHORIZATION,
    COMPLETED,
    FAILED,
    CANCELLED,
    EXPIRED
}

/**
 * Structured External Task Envelope contract (Section 27).
 * Allows external AI assistants (ChatGPT, Claude, custom agents) to communicate
 * with Morph through an authenticated, provider-neutral, strictly budgeted interface.
 */
data class ExternalTaskEnvelope(
    val requestId: String = UUID.randomUUID().toString(),
    val conversationId: String = "conv-external-default",
    val projectId: String = "project-default",
    val taskId: String = UUID.randomUUID().toString(),
    val source: String = "external-ai-assistant",
    val intent: String,
    val instruction: String,
    val contextReferences: List<String> = emptyList(),
    val artifactReferences: List<String> = emptyList(),
    val constraints: List<String> = emptyList(),
    val authorizationScope: String = "STANDARD",
    val requestedOutputFormat: String = "JSON",
    val priority: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val expirationDeadline: Long = System.currentTimeMillis() + (30 * 60 * 1000L), // 30 min default
    val correlationId: String? = null
) {
    fun toJson(): String {
        val root = JSONObject()
        root.put("requestId", requestId)
        root.put("conversationId", conversationId)
        root.put("projectId", projectId)
        root.put("taskId", taskId)
        root.put("source", source)
        root.put("intent", intent)
        root.put("instruction", instruction)
        root.put("contextReferences", JSONArray(contextReferences))
        root.put("artifactReferences", JSONArray(artifactReferences))
        root.put("constraints", JSONArray(constraints))
        root.put("authorizationScope", authorizationScope)
        root.put("requestedOutputFormat", requestedOutputFormat)
        root.put("priority", priority)
        root.put("createdAt", createdAt)
        root.put("expirationDeadline", expirationDeadline)
        correlationId?.let { root.put("correlationId", it) }
        return root.toString()
    }

    companion object {
        fun fromJson(jsonStr: String): ExternalTaskEnvelope {
            val obj = JSONObject(jsonStr)
            val contextRefs = mutableListOf<String>()
            obj.optJSONArray("contextReferences")?.let { arr ->
                for (i in 0 until arr.length()) contextRefs.add(arr.getString(i))
            }
            val artifactRefs = mutableListOf<String>()
            obj.optJSONArray("artifactReferences")?.let { arr ->
                for (i in 0 until arr.length()) artifactRefs.add(arr.getString(i))
            }
            val constraintsList = mutableListOf<String>()
            obj.optJSONArray("constraints")?.let { arr ->
                for (i in 0 until arr.length()) constraintsList.add(arr.getString(i))
            }

            return ExternalTaskEnvelope(
                requestId = obj.optString("requestId", UUID.randomUUID().toString()),
                conversationId = obj.optString("conversationId", "conv-external-default"),
                projectId = obj.optString("projectId", "project-default"),
                taskId = obj.optString("taskId", UUID.randomUUID().toString()),
                source = obj.optString("source", "external-ai-assistant"),
                intent = obj.getString("intent"),
                instruction = obj.getString("instruction"),
                contextReferences = contextRefs,
                artifactReferences = artifactRefs,
                constraints = constraintsList,
                authorizationScope = obj.optString("authorizationScope", "STANDARD"),
                requestedOutputFormat = obj.optString("requestedOutputFormat", "JSON"),
                priority = obj.optInt("priority", 0),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                expirationDeadline = obj.optLong("expirationDeadline", System.currentTimeMillis() + (30 * 60 * 1000L)),
                correlationId = if (obj.has("correlationId")) obj.getString("correlationId") else null
            )
        }
    }
}

/**
 * Structured External Result Envelope contract (Section 28).
 * Machine-readable, verifiable response containing artifacts, changes, tests, and provenance.
 */
data class ExternalResultEnvelope(
    val requestId: String,
    val taskId: String,
    val status: ExternalTaskStatus,
    val resultSummary: String,
    val structuredData: Map<String, Any?> = emptyMap(),
    val artifacts: List<String> = emptyList(),
    val changes: List<String> = emptyList(),
    val testsPassed: List<String> = emptyList(),
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val nextAction: String? = null,
    val provenance: Map<String, String> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val correlationId: String? = null
) {
    fun toJson(): String {
        val root = JSONObject()
        root.put("requestId", requestId)
        root.put("taskId", taskId)
        root.put("status", status.name)
        root.put("resultSummary", resultSummary)
        root.put("structuredData", JSONObject(structuredData))
        root.put("artifacts", JSONArray(artifacts))
        root.put("changes", JSONArray(changes))
        root.put("testsPassed", JSONArray(testsPassed))
        root.put("errors", JSONArray(errors))
        root.put("warnings", JSONArray(warnings))
        nextAction?.let { root.put("nextAction", it) }
        root.put("provenance", JSONObject(provenance))
        root.put("createdAt", createdAt)
        completedAt?.let { root.put("completedAt", it) }
        correlationId?.let { root.put("correlationId", it) }
        return root.toString()
    }
}

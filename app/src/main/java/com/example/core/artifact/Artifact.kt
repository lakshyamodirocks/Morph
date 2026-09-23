package com.example.core.artifact

import com.example.core.context.ArtifactReference
import com.example.core.workspace.WorkspaceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Standard artifact types for cross-model collaboration in Morph.
 */
object ArtifactType {
    const val APP_SPECIFICATION = "AppSpecification"
    const val VISUAL_REFERENCE_ANALYSIS = "VisualReferenceAnalysis"
    const val UI_PLAN = "UIPlan"
    const val CODE_PATCH = "CodePatch"
    const val REVIEW_REPORT = "ReviewReport"
    const val TEST_REPORT = "TestReport"
    const val ROUTING_DECISION = "RoutingDecision"
    const val WORKFLOW_PLAN = "WorkflowPlan"
    const val FINAL_RESULT = "FinalResult"
}

/**
 * Data sensitivity classification for artifacts.
 */
enum class ArtifactSensitivity {
    PUBLIC,
    INTERNAL,
    CONFIDENTIAL,
    RESTRICTED
}

/**
 * Provenance tracking record for artifacts.
 * Records the exact source model, task, workflow, input references, and location that generated the artifact.
 */
data class ArtifactProvenance(
    val sourceModel: String? = null,
    val sourceTask: String? = null,
    val sourceWorkflow: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val inputReferences: List<String> = emptyList(),
    val executionLocation: String? = null
)

/**
 * Structured artifact representing discrete outputs exchanged across workflow steps.
 * Invariant: Models collaborate via structured artifacts rather than massive conversational handoffs.
 */
data class Artifact(
    val id: String = UUID.randomUUID().toString(),
    val type: String, // e.g. AppSpecification, UIPlan, CodePatch, etc.
    val name: String,
    val uri: String, // e.g. "artifact://designs/hero.json"
    val mimeType: String = "application/json",
    val content: String,
    val schemaVersion: String = "1.0",
    val version: Int = 1,
    val sourceTask: String? = null,
    val sourceWorkflow: String? = null,
    val sourceModel: String? = null,
    val provenance: ArtifactProvenance? = null,
    val sensitivity: ArtifactSensitivity = ArtifactSensitivity.INTERNAL,
    val checksum: String? = null,
    val metadata: Map<String, String> = emptyMap(),
    val producerTaskId: String? = sourceTask,
    val producerStepId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val artifactId: String get() = id

    fun toReference(summary: String? = null): ArtifactReference = ArtifactReference(
        uri = uri,
        name = name,
        mimeType = mimeType,
        summary = summary ?: metadata["summary"] ?: "Artifact type: $type"
    )
}

/**
 * Repository for storing, versioning, and querying artifacts.
 */
interface ArtifactStore {
    val artifacts: StateFlow<List<Artifact>>

    suspend fun saveArtifact(artifact: Artifact): Artifact
    suspend fun getArtifact(id: String): Artifact?
    suspend fun getArtifactByUri(uri: String): Artifact?
    suspend fun listArtifacts(producerStepId: String? = null): List<Artifact>
    suspend fun listByType(type: String): List<Artifact>
}

/**
 * Thread-safe default artifact store optionally integrated with WorkspaceManager.
 */
class DefaultArtifactStore(
    private val workspaceManager: WorkspaceManager? = null
) : ArtifactStore {

    private val mutex = Mutex()
    private val store = ConcurrentHashMap<String, Artifact>()

    private val _artifacts = MutableStateFlow<List<Artifact>>(emptyList())
    override val artifacts: StateFlow<List<Artifact>> = _artifacts.asStateFlow()

    override suspend fun saveArtifact(artifact: Artifact): Artifact = mutex.withLock {
        store[artifact.id] = artifact
        _artifacts.value = store.values.toList()

        // Optionally persist artifact to workspace if available
        workspaceManager?.let { wm ->
            val safeName = artifact.name.replace(" ", "_").replace("/", "_")
            val path = "/workspace/artifacts/${artifact.id}_$safeName"
            wm.writeFile(path, artifact.content, artifact.mimeType)
        }

        artifact
    }

    override suspend fun getArtifact(id: String): Artifact? {
        return store[id]
    }

    override suspend fun getArtifactByUri(uri: String): Artifact? {
        return store.values.find { it.uri == uri }
    }

    override suspend fun listArtifacts(producerStepId: String?): List<Artifact> {
        return store.values.filter {
            producerStepId == null || it.producerStepId == producerStepId
        }.sortedByDescending { it.createdAt }
    }

    override suspend fun listByType(type: String): List<Artifact> {
        return store.values.filter { it.type == type }.sortedByDescending { it.createdAt }
    }
}

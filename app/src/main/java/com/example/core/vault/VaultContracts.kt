package com.example.core.vault

import com.example.core.operation.Actor
import kotlinx.coroutines.flow.StateFlow

/**
 * Canonical directories of the Morph Knowledge Vault.
 * Stored in /workspace/MorphVault/
 */
object VaultFolder {
    const val ROOT = "/workspace/MorphVault"
    const val SYSTEM = "00-system"
    const val MEMORY = "01-memory"
    const val PROJECTS = "02-projects"
    const val ARCHITECTURE = "03-architecture"
    const val DECISIONS = "04-decisions"
    const val WORKFLOWS = "05-workflows"
    const val AGENTS = "06-agents"
    const val MODELS = "07-models"
    const val CAPABILITIES = "08-capabilities"
    const val ARTIFACTS = "09-artifacts"
    const val RESEARCH = "10-research"
    const val DESIGN = "11-design"
    const val SETTINGS = "12-settings"
    const val TASKS = "13-tasks"
    const val HISTORY = "14-history"
    const val FUTURE = "15-future"
    const val INBOX = "99-inbox"

    val ALL_STANDARD = listOf(
        SYSTEM,
        MEMORY,
        PROJECTS,
        ARCHITECTURE,
        DECISIONS,
        WORKFLOWS,
        AGENTS,
        MODELS,
        CAPABILITIES,
        ARTIFACTS,
        RESEARCH,
        DESIGN,
        SETTINGS,
        TASKS,
        HISTORY,
        FUTURE,
        INBOX
    )
}

/**
 * Standard typed note classifications in the Morph Knowledge Vault.
 */
enum class VaultNoteType {
    MEMORY,
    PROJECT,
    ARCHITECTURE,
    DECISION,
    WORKFLOW,
    AGENT,
    MODEL,
    CAPABILITY,
    ARTIFACT,
    RESEARCH,
    DESIGN,
    SETTING,
    TASK,
    HISTORY,
    FUTURE_WORK,
    SESSION;

    val folderName: String
        get() = when (this) {
            MEMORY -> VaultFolder.MEMORY
            PROJECT -> VaultFolder.PROJECTS
            ARCHITECTURE -> VaultFolder.ARCHITECTURE
            DECISION -> VaultFolder.DECISIONS
            WORKFLOW -> VaultFolder.WORKFLOWS
            AGENT -> VaultFolder.AGENTS
            MODEL -> VaultFolder.MODELS
            CAPABILITY -> VaultFolder.CAPABILITIES
            ARTIFACT -> VaultFolder.ARTIFACTS
            RESEARCH -> VaultFolder.RESEARCH
            DESIGN -> VaultFolder.DESIGN
            SETTING -> VaultFolder.SETTINGS
            TASK -> VaultFolder.TASKS
            HISTORY -> VaultFolder.HISTORY
            FUTURE_WORK -> VaultFolder.FUTURE
            SESSION -> VaultFolder.INBOX
        }
}

/**
 * Conflict state between memory proposals, user notes, and system facts.
 */
enum class VaultConflictStatus {
    CONSISTENT,
    CONFLICTED,
    STALE,
    SUPERSEDED,
    UNVERIFIED
}

/**
 * Typed relationship between vault documents.
 */
enum class VaultRelationType {
    AFFECTS,
    PRODUCES,
    USED_BY,
    AUTHORIZED_BY,
    INFORMS,
    MODIFIES,
    REFERENCES,
    SUPERSEDES,
    DERIVED_FROM
}

/**
 * Forward link from one note to another target note, artifact, or workflow.
 */
data class VaultLink(
    val targetId: String,
    val targetTitle: String,
    val relationType: VaultRelationType = VaultRelationType.REFERENCES,
    val alias: String? = null,
    val isExternalReference: Boolean = false
)

/**
 * Backlink representing an incoming reference from another note.
 */
data class VaultBacklink(
    val sourceId: String,
    val sourceTitle: String,
    val sourceFolder: String,
    val relationType: VaultRelationType = VaultRelationType.REFERENCES
)

/**
 * Provenance tracking record for vault modifications.
 */
data class VaultProvenance(
    val source: String = "morph-runtime",
    val author: String = "user",
    val actor: String = Actor.USER.name,
    val timestamp: Long = System.currentTimeMillis(),
    val version: Int = 1,
    val model: String? = null,
    val workflow: String? = null,
    val reason: String? = null,
    val authorizationToken: String? = null
)

/**
 * Machine-readable metadata (frontmatter/properties) for a vault note.
 */
data class VaultNoteMetadata(
    val id: String,
    val type: VaultNoteType,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val status: String = "active",
    val project: String? = null,
    val tags: List<String> = emptyList(),
    val links: List<VaultLink> = emptyList(),
    val sensitivity: String = "INTERNAL",
    val author: String = "system",
    val version: Int = 1,
    val checksum: String? = null,
    val customProperties: Map<String, String> = emptyMap()
)

/**
 * Durable, inspectable knowledge document within the Morph Vault.
 */
data class VaultNote(
    val id: String,
    val folder: String,
    val title: String,
    val content: String,
    val type: VaultNoteType,
    val metadata: VaultNoteMetadata,
    val links: List<VaultLink> = emptyList(),
    val backlinks: List<VaultBacklink> = emptyList(),
    val conflictStatus: VaultConflictStatus = VaultConflictStatus.CONSISTENT,
    val provenance: VaultProvenance = VaultProvenance(),
    val version: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val filePath: String = "${VaultFolder.ROOT}/$folder/$id.md"
)

/**
 * Search criteria for querying the vault.
 */
data class VaultSearchQuery(
    val query: String = "",
    val folder: String? = null,
    val type: VaultNoteType? = null,
    val tag: String? = null,
    val project: String? = null,
    val conflictStatus: VaultConflictStatus? = null
)

/**
 * Ranked search result from the vault index.
 */
data class VaultSearchResult(
    val note: VaultNote,
    val relevanceScore: Float,
    val matchedField: String,
    val snippet: String
)

/**
 * Contract governing the Morph Knowledge Vault.
 *
 * Invariant: Morph owns the vault. Models do not own the vault.
 * Models can propose changes; Morph authorizes and persists them.
 */
interface VaultManager {
    val notes: StateFlow<List<VaultNote>>
    val indexedFolders: StateFlow<List<String>>

    suspend fun initializeVault()
    suspend fun saveNote(note: VaultNote, authorizingActor: Actor = Actor.USER): VaultNote
    suspend fun getNote(id: String): VaultNote?
    suspend fun getNoteByTitle(title: String): VaultNote?
    suspend fun listNotes(folder: String? = null, type: VaultNoteType? = null): List<VaultNote>
    suspend fun search(query: VaultSearchQuery): List<VaultSearchResult>
    suspend fun deleteNote(id: String, authorizingActor: Actor = Actor.USER): Boolean
    suspend fun getBacklinks(noteId: String): List<VaultBacklink>
    suspend fun resolveConflict(noteId: String, winningContent: String, actor: Actor = Actor.USER): VaultNote?
    suspend fun exportVaultAsMarkdown(): Map<String, String>
}

package com.example.core.memory

import com.example.core.operation.Actor
import com.example.core.security.SecurityManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Conceptual scopes of persistent Morph memory.
 * Cleanly separates session, project, user, workflow, artifact, and ephemeral boundaries.
 */
enum class MemoryScope {
    SESSION,
    WORKFLOW,
    PROJECT,
    USER,
    ARTIFACT,
    EPHEMERAL
}

/**
 * Structured request for reading memory entries with scope and category filtering.
 */
data class MemoryReadRequest(
    val scope: MemoryScope,
    val key: String? = null,
    val category: String? = null
)

/**
 * Structured proposal for writing or updating a persistent memory entry.
 * Models may propose: "remember X" — Morph decides whether that becomes persistent memory.
 */
data class MemoryWriteProposal(
    val scope: MemoryScope,
    val key: String,
    val value: String,
    val category: String = "general",
    val rationale: String? = null,
    val proposedByModel: String? = null
)

/**
 * Outcome of a MemoryWriteProposal review.
 */
sealed interface MemoryProposalDecision {
    data class Approved(val entry: MemoryEntry) : MemoryProposalDecision
    data class Rejected(val reason: String) : MemoryProposalDecision
}

/**
 * Immutable memory entry stored by Morph.
 */
data class MemoryEntry(
    val key: String,
    val value: String,
    val scope: MemoryScope,
    val category: String = "general",
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedBy: String = "system"
)

/**
 * Interface governing persistent memory in Morph.
 *
 * Invariant: Models do NOT own persistent memory.
 * All mutations MUST pass through authorization checks and cannot be directly written by a model.
 */
interface MemoryStore {
    val entries: StateFlow<List<MemoryEntry>>

    fun get(scope: MemoryScope, key: String): MemoryEntry?
    fun list(scope: MemoryScope, category: String? = null): List<MemoryEntry>
    fun read(request: MemoryReadRequest): List<MemoryEntry>

    suspend fun proposeWrite(
        proposal: MemoryWriteProposal,
        authorizingActor: Actor = Actor.USER
    ): MemoryProposalDecision

    suspend fun set(
        scope: MemoryScope,
        key: String,
        value: String,
        category: String = "general",
        actor: Actor
    ): Boolean

    suspend fun delete(
        scope: MemoryScope,
        key: String,
        actor: Actor
    ): Boolean

    suspend fun clear(scope: MemoryScope, actor: Actor): Boolean
}

/**
 * Thread-safe default memory store backed by state flows and mutex locks.
 * Strictly enforces actor authorization: MODEL actors cannot mutate memory directly.
 */
class DefaultMemoryStore(
    private val securityManager: SecurityManager? = null,
    private val vaultManager: com.example.core.vault.VaultManager? = null,
    private val eventBus: com.example.core.event.EventBus? = null
) : MemoryStore {

    private val mutex = Mutex()
    private val storage = ConcurrentHashMap<String, MemoryEntry>()

    private val _entries = MutableStateFlow<List<MemoryEntry>>(emptyList())
    override val entries: StateFlow<List<MemoryEntry>> = _entries.asStateFlow()

    private fun compoundKey(scope: MemoryScope, key: String): String = "${scope.name}:$key"

    override fun get(scope: MemoryScope, key: String): MemoryEntry? {
        return storage[compoundKey(scope, key)]
    }

    override fun list(scope: MemoryScope, category: String?): List<MemoryEntry> {
        return storage.values.filter { entry ->
            entry.scope == scope && (category == null || entry.category == category)
        }
    }

    override fun read(request: MemoryReadRequest): List<MemoryEntry> {
        if (request.key != null) {
            val single = get(request.scope, request.key)
            return if (single != null && (request.category == null || single.category == request.category)) {
                listOf(single)
            } else {
                emptyList()
            }
        }
        return list(request.scope, request.category)
    }

    override suspend fun proposeWrite(
        proposal: MemoryWriteProposal,
        authorizingActor: Actor
    ): MemoryProposalDecision = mutex.withLock {
        // Architectural Invariant: Models can NEVER directly authorize persistent memory mutations!
        if (authorizingActor == Actor.MODEL) {
            eventBus?.publish(
                com.example.core.event.HostEvent.MemoryRejected(
                    key = proposal.key,
                    reason = "Authorizing actor cannot be MODEL. Morph security requires USER or SYSTEM authorization."
                )
            )
            return@withLock MemoryProposalDecision.Rejected(
                "Authorizing actor cannot be MODEL. Morph security requires USER or SYSTEM authorization."
            )
        }

        val existing = storage[compoundKey(proposal.scope, proposal.key)]
        var conflictStatus = com.example.core.vault.VaultConflictStatus.CONSISTENT
        if (existing != null && existing.value != proposal.value) {
            conflictStatus = com.example.core.vault.VaultConflictStatus.CONFLICTED
            eventBus?.publish(
                com.example.core.event.HostEvent.MemoryConflictDetected(
                    key = proposal.key,
                    existingValue = existing.value,
                    proposedValue = proposal.value
                )
            )
        }

        val entry = MemoryEntry(
            key = proposal.key,
            value = proposal.value,
            scope = proposal.scope,
            category = proposal.category,
            updatedAt = System.currentTimeMillis(),
            updatedBy = authorizingActor.name
        )

        storage[compoundKey(proposal.scope, proposal.key)] = entry
        _entries.value = storage.values.toList()

        // Sync with Morph Vault
        vaultManager?.let { vm ->
            val noteId = "memory-${proposal.scope.name.lowercase()}-${proposal.key.lowercase().replace(" ", "-")}"
            val vaultNote = com.example.core.vault.VaultNote(
                id = noteId,
                folder = com.example.core.vault.VaultFolder.MEMORY,
                title = "Memory: ${proposal.key}",
                content = """
                    # Memory: ${proposal.key}
                    
                    **Scope:** ${proposal.scope.name}
                    **Category:** ${proposal.category}
                    **Value:**
                    ```
                    ${proposal.value}
                    ```
                    
                    **Rationale:** ${proposal.rationale ?: "Direct memory write"}
                """.trimIndent(),
                type = com.example.core.vault.VaultNoteType.MEMORY,
                metadata = com.example.core.vault.VaultNoteMetadata(
                    id = noteId,
                    type = com.example.core.vault.VaultNoteType.MEMORY,
                    title = "Memory: ${proposal.key}",
                    tags = listOf("memory", proposal.scope.name.lowercase(), proposal.category),
                    customProperties = mapOf("scope" to proposal.scope.name, "key" to proposal.key)
                ),
                conflictStatus = conflictStatus,
                provenance = com.example.core.vault.VaultProvenance(
                    source = "MemoryStore",
                    author = authorizingActor.name,
                    actor = authorizingActor.name,
                    model = proposal.proposedByModel,
                    reason = proposal.rationale
                )
            )
            runCatching { vm.saveNote(vaultNote, authorizingActor) }
        }

        eventBus?.publish(com.example.core.event.HostEvent.MemoryAccepted(key = proposal.key, scope = proposal.scope.name))
        MemoryProposalDecision.Approved(entry)
    }

    override suspend fun set(
        scope: MemoryScope,
        key: String,
        value: String,
        category: String,
        actor: Actor
    ): Boolean = mutex.withLock {
        // Architectural Invariant: A model cannot directly mutate persistent memory!
        if (actor == Actor.MODEL) {
            return false
        }

        val existing = storage[compoundKey(scope, key)]
        if (existing != null && existing.value != value) {
            eventBus?.publish(
                com.example.core.event.HostEvent.MemoryConflictDetected(
                    key = key,
                    existingValue = existing.value,
                    proposedValue = value
                )
            )
        }

        val entry = MemoryEntry(
            key = key,
            value = value,
            scope = scope,
            category = category,
            updatedAt = System.currentTimeMillis(),
            updatedBy = actor.name
        )

        storage[compoundKey(scope, key)] = entry
        _entries.value = storage.values.toList()

        vaultManager?.let { vm ->
            val noteId = "memory-${scope.name.lowercase()}-${key.lowercase().replace(" ", "-")}"
            val vaultNote = com.example.core.vault.VaultNote(
                id = noteId,
                folder = com.example.core.vault.VaultFolder.MEMORY,
                title = "Memory: $key",
                content = "### $key\n\n$value",
                type = com.example.core.vault.VaultNoteType.MEMORY,
                metadata = com.example.core.vault.VaultNoteMetadata(
                    id = noteId,
                    type = com.example.core.vault.VaultNoteType.MEMORY,
                    title = "Memory: $key",
                    tags = listOf("memory", scope.name.lowercase(), category)
                ),
                provenance = com.example.core.vault.VaultProvenance(
                    source = "MemoryStore",
                    author = actor.name,
                    actor = actor.name
                )
            )
            runCatching { vm.saveNote(vaultNote, actor) }
        }

        true
    }

    override suspend fun delete(scope: MemoryScope, key: String, actor: Actor): Boolean = mutex.withLock {
        if (actor == Actor.MODEL) {
            return false
        }

        val removed = storage.remove(compoundKey(scope, key)) != null
        if (removed) {
            _entries.value = storage.values.toList()
            vaultManager?.let { vm ->
                val noteId = "memory-${scope.name.lowercase()}-${key.lowercase().replace(" ", "-")}"
                runCatching { vm.deleteNote(noteId, actor) }
            }
        }
        removed
    }

    override suspend fun clear(scope: MemoryScope, actor: Actor): Boolean = mutex.withLock {
        if (actor == Actor.MODEL) {
            return false
        }

        val keysToRemove = storage.keys().toList().filter { it.startsWith("${scope.name}:") }
        for (k in keysToRemove) {
            storage.remove(k)
        }
        _entries.value = storage.values.toList()
        true
    }
}

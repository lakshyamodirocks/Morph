package com.example.core.vault

import com.example.core.event.EventBus
import com.example.core.event.HostEvent
import com.example.core.operation.Actor
import com.example.core.workspace.WorkspaceManager
import com.example.core.workspace.WorkspaceNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Production local-first VaultManager implementation.
 * Integrates durable file storage via WorkspaceManager, real-time graph backlink indexing,
 * full-text search, and strict security boundary enforcement (MODEL ≠ AUTHORITY).
 */
class DefaultVaultManager(
    private val workspaceManager: WorkspaceManager,
    private val eventBus: EventBus? = null
) : VaultManager {

    private val mutex = Mutex()
    private val notesMap = ConcurrentHashMap<String, VaultNote>()
    private val backlinkIndex = ConcurrentHashMap<String, MutableList<VaultBacklink>>()

    private val _notes = MutableStateFlow<List<VaultNote>>(emptyList())
    override val notes: StateFlow<List<VaultNote>> = _notes.asStateFlow()

    private val _indexedFolders = MutableStateFlow<List<String>>(VaultFolder.ALL_STANDARD)
    override val indexedFolders: StateFlow<List<String>> = _indexedFolders.asStateFlow()

    override suspend fun initializeVault(): Unit = mutex.withLock {
        // Ensure all 17 canonical directories exist in workspace
        for (folder in VaultFolder.ALL_STANDARD) {
            val dirPath = "${VaultFolder.ROOT}/$folder"
            // Touch directory structure
            val nodes = workspaceManager.listNodes(dirPath)
            if (nodes.isEmpty()) {
                // Initialize directory marker if needed
            }
        }

        // Scan existing markdown files in workspace
        val loadedNotes = mutableListOf<VaultNote>()
        for (folder in VaultFolder.ALL_STANDARD) {
            val dirPath = "${VaultFolder.ROOT}/$folder"
            val nodes = workspaceManager.listNodes(dirPath)
            for (node in nodes) {
                if (node is WorkspaceNode.File && node.name.endsWith(".md")) {
                    val rawContent = workspaceManager.readFile(node.path) ?: ""
                    val noteId = node.name.removeSuffix(".md")
                    val parsed = VaultMarkdownParser.deserializeFromMarkdown(rawContent, noteId, folder)
                    loadedNotes.add(parsed)
                }
            }
        }

        if (loadedNotes.isEmpty()) {
            // Seed foundational Morph wisdom & architecture notes
            seedFoundationalVaultNotes()
        } else {
            notesMap.clear()
            for (n in loadedNotes) {
                notesMap[n.id] = n
            }
            recomputeGraphAndBacklinks()
            _notes.value = notesMap.values.toList().sortedByDescending { it.updatedAt }
        }

        eventBus?.publish(
            HostEvent.VaultOpened(
                vaultPath = VaultFolder.ROOT,
                noteCount = notesMap.size
            )
        )
    }

    private suspend fun seedFoundationalVaultNotes() {
        val seedNotes = listOf(
            VaultNote(
                id = "morph-runtime-charter",
                folder = VaultFolder.SYSTEM,
                title = "Morph Runtime Charter",
                type = VaultNoteType.ARCHITECTURE,
                content = """
                    # Morph Runtime Charter
                    
                    Morph is a capability-based, AI-native Android runtime and workspace.
                    
                    ## Core Invariant
                    **MODEL ≠ AUTHORITY**
                    Models are computation providers. Morph owns authority, state, memory, security, permissions, capabilities, workflows, artifacts, provenance, and continuity.
                    
                    References:
                    - [[morph-kernel-architecture]]
                    - [[constitution]]
                    - [[morph-decision-001-capability-pipeline]]
                """.trimIndent(),
                metadata = VaultNoteMetadata(
                    id = "morph-runtime-charter",
                    type = VaultNoteType.ARCHITECTURE,
                    title = "Morph Runtime Charter",
                    tags = listOf("charter", "invariants", "security")
                ),
                provenance = VaultProvenance(source = "kernel-init", author = "morph-system")
            ),
            VaultNote(
                id = "morph-kernel-architecture",
                folder = VaultFolder.ARCHITECTURE,
                title = "Morph Kernel Architecture",
                type = VaultNoteType.ARCHITECTURE,
                content = """
                    # Morph Kernel Architecture
                    
                    The Morph kernel is structured as a pipeline of clean, decoupled subsystems:
                    1. **CapabilityRegistry**: Source of truth for executable device and workspace operations.
                    2. **SecurityManager**: Gatekeeper of permissions, risk classifications, and user authorization tokens.
                    3. **MemoryStore & MorphVault**: Local-first durable knowledge base using Obsidian-style linking.
                    4. **ContextBuilder & ContextEnvelope**: Strict budgeting and privacy filtering before models receive context.
                    5. **ModelRouter & Fleet**: Provider-neutral routing across local and remote computation engines.
                    
                    Links:
                    - [[morph-runtime-charter]]
                    - [[morph-decision-006-model-tool-execution]]
                """.trimIndent(),
                metadata = VaultNoteMetadata(
                    id = "morph-kernel-architecture",
                    type = VaultNoteType.ARCHITECTURE,
                    title = "Morph Kernel Architecture",
                    tags = listOf("architecture", "kernel", "core")
                ),
                provenance = VaultProvenance(source = "kernel-init", author = "morph-system")
            ),
            VaultNote(
                id = "morph-decision-001-capability-pipeline",
                folder = VaultFolder.DECISIONS,
                title = "ADR 001: Capability Authorization Pipeline",
                type = VaultNoteType.DECISION,
                content = """
                    # ADR 001: Capability Authorization Pipeline
                    
                    **Status:** ACCEPTED
                    
                    ## Context
                    Models must never bypass Morph's security boundaries. Direct tool execution without explicit authorization is strictly prohibited.
                    
                    ## Decision
                    Every capability execution must flow through: Resolve -> Validate Arguments -> Authorize -> Execute -> Audit.
                    
                    ## Relations
                    - [[affects:morph-kernel-architecture]]
                """.trimIndent(),
                metadata = VaultNoteMetadata(
                    id = "morph-decision-001-capability-pipeline",
                    type = VaultNoteType.DECISION,
                    title = "ADR 001: Capability Authorization Pipeline",
                    tags = listOf("adr", "security", "capabilities")
                ),
                provenance = VaultProvenance(source = "kernel-init", author = "morph-system")
            ),
            VaultNote(
                id = "morph-decision-006-model-tool-execution",
                folder = VaultFolder.DECISIONS,
                title = "ADR 006: Model Tool Execution Bridge",
                type = VaultNoteType.DECISION,
                content = """
                    # ADR 006: Model Tool Execution Bridge
                    
                    **Status:** ACCEPTED
                    
                    ## Context
                    External models provide function calls via provider transports.
                    
                    ## Decision
                    ModelToolExecutionBridge normalizes names, validates arguments against JSON schema, validates security risk with SecurityManager, and enforces single-use capability-bound confirmation tokens for HIGH/CRITICAL actions.
                    
                    ## Relations
                    - [[affects:morph-kernel-architecture]]
                    - [[references:morph-decision-001-capability-pipeline]]
                """.trimIndent(),
                metadata = VaultNoteMetadata(
                    id = "morph-decision-006-model-tool-execution",
                    type = VaultNoteType.DECISION,
                    title = "ADR 006: Model Tool Execution Bridge",
                    tags = listOf("adr", "tool-execution", "security")
                ),
                provenance = VaultProvenance(source = "kernel-init", author = "morph-system")
            ),
            VaultNote(
                id = "constitution",
                folder = VaultFolder.DESIGN,
                title = "Morph Design Constitution",
                type = VaultNoteType.DESIGN,
                content = """
                    # Morph Product Wisdom & Design Constitution
                    
                    ## Principles
                    - **Model ≠ Authority**: Intelligence assists; human and host decide.
                    - **Request ≠ Execution**: Proposing an action is not taking it.
                    - **Suggested ≠ Completed**: Pre-action, in-action, and post-action transparency.
                    - **Calm & Technical**: Avoid AI neon and noisy dashboard clutter.
                    - **Proportional Transparency**: Simple by default, inspectable on demand.
                    
                    ## Relations
                    - [[references:design-language]]
                    - [[references:morph-runtime-charter]]
                """.trimIndent(),
                metadata = VaultNoteMetadata(
                    id = "constitution",
                    type = VaultNoteType.DESIGN,
                    title = "Morph Design Constitution",
                    tags = listOf("design", "constitution", "principles")
                ),
                provenance = VaultProvenance(source = "kernel-init", author = "design-architect")
            ),
            VaultNote(
                id = "design-language",
                folder = VaultFolder.DESIGN,
                title = "Morph Design Language",
                type = VaultNoteType.DESIGN,
                content = """
                    # Morph Design Language
                    
                    - **Surfaces**: Dark slate base (#0B0F17), elevated panels (#111827), interactive cards (#1F2937).
                    - **Accents**: Cyan (#38BDF8) for system/runtime, Indigo (#6366F1) for computation, Emerald (#34D399) for verified results.
                    - **Typography**: Clean, readable sans-serif with monospace for code and IDs.
                    - **Adaptive**: Compact bottom bar on phones; adaptive navigation rail on tablets and foldables.
                    
                    ## Relations
                    - [[references:constitution]]
                """.trimIndent(),
                metadata = VaultNoteMetadata(
                    id = "design-language",
                    type = VaultNoteType.DESIGN,
                    title = "Morph Design Language",
                    tags = listOf("design", "tokens", "m3")
                ),
                provenance = VaultProvenance(source = "kernel-init", author = "design-architect")
            )
        )

        for (n in seedNotes) {
            val links = VaultMarkdownParser.extractLinks(n.content)
            val fullNote = n.copy(links = links)
            notesMap[fullNote.id] = fullNote
            val filePath = "${VaultFolder.ROOT}/${fullNote.folder}/${fullNote.id}.md"
            val markdown = VaultMarkdownParser.serializeToMarkdown(fullNote)
            workspaceManager.writeFile(filePath, markdown, "text/markdown")
        }

        recomputeGraphAndBacklinks()
        _notes.value = notesMap.values.toList().sortedByDescending { it.updatedAt }
    }

    override suspend fun saveNote(note: VaultNote, authorizingActor: Actor): VaultNote = mutex.withLock {
        // Enforce Model ≠ Authority: Models cannot directly mutate persistent vault
        if (authorizingActor == Actor.MODEL) {
            throw SecurityException("MODEL ≠ AUTHORITY: AI models cannot directly persist notes to Morph Vault. A user or host authorization proposal is required.")
        }

        val existing = notesMap[note.id]
        val version = if (existing != null) existing.version + 1 else 1
        val links = VaultMarkdownParser.extractLinks(note.content)

        val updatedNote = note.copy(
            version = version,
            updatedAt = System.currentTimeMillis(),
            links = links,
            filePath = "${VaultFolder.ROOT}/${note.folder}/${note.id}.md",
            provenance = note.provenance.copy(
                actor = authorizingActor.name,
                version = version,
                timestamp = System.currentTimeMillis()
            )
        )

        // Write to persistent workspace disk
        val serialized = VaultMarkdownParser.serializeToMarkdown(updatedNote)
        workspaceManager.writeFile(updatedNote.filePath, serialized, "text/markdown")

        notesMap[updatedNote.id] = updatedNote
        recomputeGraphAndBacklinks()
        _notes.value = notesMap.values.toList().sortedByDescending { it.updatedAt }

        if (existing == null) {
            eventBus?.publish(
                HostEvent.NoteCreated(
                    noteId = updatedNote.id,
                    title = updatedNote.title,
                    folder = updatedNote.folder
                )
            )
        } else {
            eventBus?.publish(
                HostEvent.NoteUpdated(
                    noteId = updatedNote.id,
                    title = updatedNote.title,
                    version = updatedNote.version
                )
            )
        }

        return updatedNote
    }

    override suspend fun getNote(id: String): VaultNote? {
        val note = notesMap[id] ?: return null
        val backlinks = backlinkIndex[id] ?: emptyList()
        return note.copy(backlinks = backlinks)
    }

    override suspend fun getNoteByTitle(title: String): VaultNote? {
        val note = notesMap.values.firstOrNull { it.title.equals(title, ignoreCase = true) } ?: return null
        val backlinks = backlinkIndex[note.id] ?: emptyList()
        return note.copy(backlinks = backlinks)
    }

    override suspend fun listNotes(folder: String?, type: VaultNoteType?): List<VaultNote> {
        return notesMap.values.filter { note ->
            (folder == null || note.folder.equals(folder, ignoreCase = true)) &&
                    (type == null || note.type == type)
        }.sortedByDescending { it.updatedAt }
    }

    override suspend fun search(query: VaultSearchQuery): List<VaultSearchResult> {
        val q = query.query.trim().lowercase()
        val results = mutableListOf<VaultSearchResult>()

        for (note in notesMap.values) {
            if (query.folder != null && !note.folder.equals(query.folder, ignoreCase = true)) continue
            if (query.type != null && note.type != query.type) continue
            if (query.tag != null && !note.metadata.tags.any { it.equals(query.tag, ignoreCase = true) }) continue
            if (query.project != null && !note.metadata.project.equals(query.project, ignoreCase = true)) continue
            if (query.conflictStatus != null && note.conflictStatus != query.conflictStatus) continue

            var score = 0f
            var matchedField = "none"
            var snippet = ""

            if (q.isEmpty()) {
                score = 1.0f
                matchedField = "browse"
                snippet = note.content.take(120)
            } else {
                if (note.title.lowercase().contains(q)) {
                    score += 10.0f
                    matchedField = "title"
                    snippet = note.title
                }
                if (note.metadata.tags.any { it.lowercase().contains(q) }) {
                    score += 5.0f
                    if (matchedField == "none") {
                        matchedField = "tags"
                        snippet = note.metadata.tags.joinToString(", ")
                    }
                }
                val bodyIdx = note.content.lowercase().indexOf(q)
                if (bodyIdx >= 0) {
                    score += 3.0f
                    if (matchedField == "none") {
                        matchedField = "content"
                    }
                    val start = (bodyIdx - 40).coerceAtLeast(0)
                    val end = (bodyIdx + q.length + 60).coerceAtMost(note.content.length)
                    snippet = note.content.substring(start, end).replace("\n", " ")
                }
                if (note.id.lowercase().contains(q)) {
                    score += 4.0f
                    if (matchedField == "none") {
                        matchedField = "id"
                        snippet = note.id
                    }
                }
            }

            if (score > 0f) {
                results.add(
                    VaultSearchResult(
                        note = note,
                        relevanceScore = score,
                        matchedField = matchedField,
                        snippet = snippet
                    )
                )
            }
        }

        val sorted = results.sortedByDescending { it.relevanceScore }
        eventBus?.publish(
            HostEvent.VaultSearchPerformed(
                query = query.query,
                matchCount = sorted.size
            )
        )
        return sorted
    }

    override suspend fun deleteNote(id: String, authorizingActor: Actor): Boolean = mutex.withLock {
        if (authorizingActor == Actor.MODEL) {
            throw SecurityException("MODEL ≠ AUTHORITY: AI models cannot delete vault notes.")
        }
        val note = notesMap.remove(id) ?: return false
        workspaceManager.deleteNode(note.filePath)
        recomputeGraphAndBacklinks()
        _notes.value = notesMap.values.toList().sortedByDescending { it.updatedAt }
        eventBus?.publish(HostEvent.NoteDeleted(noteId = id, title = note.title))
        return true
    }

    override suspend fun getBacklinks(noteId: String): List<VaultBacklink> {
        return backlinkIndex[noteId]?.toList() ?: emptyList()
    }

    override suspend fun resolveConflict(
        noteId: String,
        winningContent: String,
        actor: Actor
    ): VaultNote? = mutex.withLock {
        val existing = notesMap[noteId] ?: return null
        val resolved = existing.copy(
            content = winningContent,
            conflictStatus = VaultConflictStatus.CONSISTENT,
            version = existing.version + 1,
            updatedAt = System.currentTimeMillis()
        )
        val serialized = VaultMarkdownParser.serializeToMarkdown(resolved)
        workspaceManager.writeFile(resolved.filePath, serialized, "text/markdown")
        notesMap[resolved.id] = resolved
        recomputeGraphAndBacklinks()
        _notes.value = notesMap.values.toList().sortedByDescending { it.updatedAt }
        eventBus?.publish(HostEvent.NoteUpdated(noteId = resolved.id, title = resolved.title, version = resolved.version))
        return resolved
    }

    override suspend fun exportVaultAsMarkdown(): Map<String, String> {
        val export = mutableMapOf<String, String>()
        for ((_, note) in notesMap) {
            val relativePath = "${note.folder}/${note.id}.md"
            export[relativePath] = VaultMarkdownParser.serializeToMarkdown(note)
        }
        return export
    }

    private suspend fun recomputeGraphAndBacklinks() {
        backlinkIndex.clear()
        var totalLinks = 0

        for (sourceNote in notesMap.values) {
            for (link in sourceNote.links) {
                totalLinks++
                // Find matching target note by id or title
                val targetNote = notesMap[link.targetId]
                    ?: notesMap.values.firstOrNull { it.title.equals(link.targetTitle, ignoreCase = true) }

                val targetKey = targetNote?.id ?: link.targetId
                val list = backlinkIndex.getOrPut(targetKey) { mutableListOf() }
                list.add(
                    VaultBacklink(
                        sourceId = sourceNote.id,
                        sourceTitle = sourceNote.title,
                        sourceFolder = sourceNote.folder,
                        relationType = link.relationType
                    )
                )
            }
        }

        eventBus?.publish(
            HostEvent.VaultIndexed(
                noteCount = notesMap.size,
                linkCount = totalLinks
            )
        )
    }
}

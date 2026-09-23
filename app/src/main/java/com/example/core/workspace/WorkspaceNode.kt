package com.example.core.workspace

/**
 * Representation of an item within the /workspace tree.
 */
sealed interface WorkspaceNode {
    val path: String
    val name: String
    val lastModified: Long

    data class Directory(
        override val path: String,
        override val name: String,
        override val lastModified: Long = System.currentTimeMillis(),
        val children: List<WorkspaceNode> = emptyList()
    ) : WorkspaceNode

    data class File(
        override val path: String,
        override val name: String,
        val sizeBytes: Long,
        val mimeType: String = "text/plain",
        override val lastModified: Long = System.currentTimeMillis(),
        val content: String? = null
    ) : WorkspaceNode
}

/**
 * Standard top-level workspace directory constants.
 */
object WorkspaceDirectories {
    const val ROOT = "/workspace"
    const val PROJECTS = "/workspace/projects"
    const val APPS = "/workspace/apps"
    const val WEBSITES = "/workspace/websites"
    const val AGENTS = "/workspace/agents"
    const val TOOLS = "/workspace/tools"
    const val AUTOMATIONS = "/workspace/automations"
    const val MODELS = "/workspace/models"
    const val MEMORY = "/workspace/memory"
    const val CONFIGS = "/workspace/configs"
    const val LOGS = "/workspace/logs"
    const val SNAPSHOTS = "/workspace/snapshots"

    val ALL_STANDARD = listOf(
        PROJECTS,
        APPS,
        WEBSITES,
        AGENTS,
        TOOLS,
        AUTOMATIONS,
        MODELS,
        MEMORY,
        CONFIGS,
        LOGS,
        SNAPSHOTS
    )
}

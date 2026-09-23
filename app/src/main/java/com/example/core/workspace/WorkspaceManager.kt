package com.example.core.workspace

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Workspace management contract governing the persistent `/workspace` tree.
 */
interface WorkspaceManager {
    val workspaceRoot: StateFlow<WorkspaceNode.Directory>

    suspend fun initializeWorkspace()
    suspend fun writeFile(path: String, content: String, mimeType: String = "text/plain"): WorkspaceNode.File
    suspend fun readFile(path: String): String?
    suspend fun listNodes(directoryPath: String): List<WorkspaceNode>
    suspend fun deleteNode(path: String): Boolean
    suspend fun createSnapshot(snapshotName: String): String
}

/**
 * Default persistent implementation backed by Android app-scoped storage or virtual filesystem.
 */
class DefaultWorkspaceManager(
    private val baseStorageDir: File? = null
) : WorkspaceManager {

    private val mutex = Mutex()

    private val memoryTree = mutableMapOf<String, WorkspaceNode>()

    private val _workspaceRoot = MutableStateFlow(
        WorkspaceNode.Directory(path = WorkspaceDirectories.ROOT, name = "workspace")
    )
    override val workspaceRoot: StateFlow<WorkspaceNode.Directory> = _workspaceRoot.asStateFlow()

    init {
        // Pre-populate standard workspace directory hierarchy
        for (dir in WorkspaceDirectories.ALL_STANDARD) {
            val name = dir.substringAfterLast('/')
            memoryTree[dir] = WorkspaceNode.Directory(path = dir, name = name)
        }
        rebuildRootTree()
    }

    override suspend fun initializeWorkspace() = mutex.withLock {
        if (baseStorageDir != null) {
            val root = File(baseStorageDir, "workspace")
            if (!root.exists()) {
                root.mkdirs()
            }
            for (std in WorkspaceDirectories.ALL_STANDARD) {
                val rel = std.removePrefix("/workspace/")
                val dir = File(root, rel)
                if (!dir.exists()) {
                    dir.mkdirs()
                }
            }
        }
        // Write initial README in /workspace/projects
        val initialReadmePath = "${WorkspaceDirectories.PROJECTS}/README.md"
        if (!memoryTree.containsKey(initialReadmePath)) {
            val readmeContent = "# Blank AI Host Workspace\nProjects and dynamic applications are stored here."
            memoryTree[initialReadmePath] = WorkspaceNode.File(
                path = initialReadmePath,
                name = "README.md",
                sizeBytes = readmeContent.toByteArray().size.toLong(),
                mimeType = "text/markdown",
                content = readmeContent
            )
        }
        rebuildRootTree()
    }

    override suspend fun writeFile(
        path: String,
        content: String,
        mimeType: String
    ): WorkspaceNode.File = mutex.withLock {
        val normalized = normalizePath(path)
        val name = normalized.substringAfterLast('/')

        if (baseStorageDir != null) {
            val rel = normalized.removePrefix("/workspace").removePrefix("/")
            val target = File(File(baseStorageDir, "workspace"), rel)
            target.parentFile?.mkdirs()
            target.writeText(content)
        }

        val fileNode = WorkspaceNode.File(
            path = normalized,
            name = name,
            sizeBytes = content.toByteArray().size.toLong(),
            mimeType = mimeType,
            content = content
        )
        memoryTree[normalized] = fileNode
        rebuildRootTree()
        fileNode
    }

    override suspend fun readFile(path: String): String? = mutex.withLock {
        val normalized = normalizePath(path)
        val memoryNode = memoryTree[normalized]
        if (memoryNode is WorkspaceNode.File && memoryNode.content != null) {
            return memoryNode.content
        }

        if (baseStorageDir != null) {
            val rel = normalized.removePrefix("/workspace").removePrefix("/")
            val target = File(File(baseStorageDir, "workspace"), rel)
            if (target.exists() && target.isFile) {
                return target.readText()
            }
        }
        return null
    }

    override suspend fun listNodes(directoryPath: String): List<WorkspaceNode> = mutex.withLock {
        val normalized = normalizePath(directoryPath)
        memoryTree.values.filter {
            it.path != normalized && it.path.startsWith(normalized) &&
                it.path.removePrefix("$normalized/").indexOf('/') == -1
        }
    }

    override suspend fun deleteNode(path: String): Boolean = mutex.withLock {
        val normalized = normalizePath(path)
        val removed = memoryTree.remove(normalized) != null
        if (baseStorageDir != null) {
            val rel = normalized.removePrefix("/workspace").removePrefix("/")
            val target = File(File(baseStorageDir, "workspace"), rel)
            if (target.exists()) {
                target.deleteRecursively()
            }
        }
        rebuildRootTree()
        removed
    }

    override suspend fun createSnapshot(snapshotName: String): String = mutex.withLock {
        val snapshotId = "snapshot-${System.currentTimeMillis()}-$snapshotName"
        val path = "${WorkspaceDirectories.SNAPSHOTS}/$snapshotId.json"
        val manifest = """{"snapshotId": "$snapshotId", "name": "$snapshotName", "timestamp": ${System.currentTimeMillis()}, "nodeCount": ${memoryTree.size}}"""
        memoryTree[path] = WorkspaceNode.File(
            path = path,
            name = "$snapshotId.json",
            sizeBytes = manifest.toByteArray().size.toLong(),
            mimeType = "application/json",
            content = manifest
        )
        rebuildRootTree()
        snapshotId
    }

    private fun rebuildRootTree() {
        val children = WorkspaceDirectories.ALL_STANDARD.map { dirPath ->
            val dirName = dirPath.substringAfterLast('/')
            val filesInDir = memoryTree.values.filter {
                it.path.startsWith("$dirPath/") && it.path.removePrefix("$dirPath/").indexOf('/') == -1
            }
            WorkspaceNode.Directory(
                path = dirPath,
                name = dirName,
                children = filesInDir
            )
        }
        _workspaceRoot.value = WorkspaceNode.Directory(
            path = WorkspaceDirectories.ROOT,
            name = "workspace",
            children = children
        )
    }

    private fun normalizePath(rawPath: String): String {
        return if (rawPath.startsWith("/workspace")) {
            rawPath
        } else {
            "/workspace/${rawPath.trimStart('/')}"
        }
    }
}

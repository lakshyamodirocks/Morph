package com.example.core.vault

import java.util.regex.Pattern

/**
 * Obsidian-compatible Markdown and Frontmatter Parser.
 * Serializes and deserializes structured VaultNote instances with metadata, properties, and wikilinks.
 */
object VaultMarkdownParser {

    private val WIKILINK_PATTERN = Pattern.compile("\\[\\[([^\\]]+)\\]\\]")
    private val FRONTMATTER_PATTERN = Pattern.compile("^---\\s*\\n([\\s\\S]*?)\\n---\\s*\\n([\\s\\S]*)$")

    /**
     * Extracts all wikilinks from Markdown content.
     * Supports formats:
     * - [[NoteTitle]]
     * - [[NoteTitle|Custom Display]]
     * - [[relation:NoteTitle]] (e.g. [[affects:ArchitectureNote]])
     * - [[artifact://notes/spec.txt]]
     */
    fun extractLinks(content: String): List<VaultLink> {
        val links = mutableListOf<VaultLink>()
        val matcher = WIKILINK_PATTERN.matcher(content)

        while (matcher.find()) {
            val raw = matcher.group(1)?.trim() ?: continue
            val parts = raw.split("|")
            val targetAndRelation = parts[0].trim()
            val alias = if (parts.size > 1) parts[1].trim() else null

            var relation = VaultRelationType.REFERENCES
            var target = targetAndRelation

            val colonIdx = targetAndRelation.indexOf(':')
            if (colonIdx > 0 && !targetAndRelation.startsWith("artifact://") && !targetAndRelation.startsWith("workflow://") && !targetAndRelation.startsWith("task://")) {
                val relPrefix = targetAndRelation.substring(0, colonIdx).uppercase()
                val potentialRel = runCatching { VaultRelationType.valueOf(relPrefix) }.getOrNull()
                if (potentialRel != null) {
                    relation = potentialRel
                    target = targetAndRelation.substring(colonIdx + 1).trim()
                }
            }

            val isExternal = target.startsWith("artifact://") || target.startsWith("workflow://") || target.startsWith("task://") || target.startsWith("http://") || target.startsWith("https://")
            val targetId = target.lowercase().replace(" ", "-")

            links.add(
                VaultLink(
                    targetId = targetId,
                    targetTitle = target,
                    relationType = relation,
                    alias = alias,
                    isExternalReference = isExternal
                )
            )
        }

        return links
    }

    /**
     * Serializes a VaultNote to frontmatter Markdown format.
     */
    fun serializeToMarkdown(note: VaultNote): String {
        val sb = StringBuilder()
        sb.appendLine("---")
        sb.appendLine("id: ${note.id}")
        sb.appendLine("type: ${note.type.name}")
        sb.appendLine("title: ${escapeFrontmatterValue(note.title)}")
        sb.appendLine("folder: ${note.folder}")
        sb.appendLine("created: ${note.createdAt}")
        sb.appendLine("updated: ${note.updatedAt}")
        sb.appendLine("version: ${note.version}")
        sb.appendLine("status: ${note.metadata.status}")
        sb.appendLine("conflict: ${note.conflictStatus.name}")
        if (note.metadata.project != null) {
            sb.appendLine("project: ${note.metadata.project}")
        }
        if (note.metadata.tags.isNotEmpty()) {
            sb.appendLine("tags:")
            for (tag in note.metadata.tags) {
                sb.appendLine("  - $tag")
            }
        }
        if (note.provenance.model != null) {
            sb.appendLine("model: ${note.provenance.model}")
        }
        if (note.provenance.workflow != null) {
            sb.appendLine("workflow: ${note.provenance.workflow}")
        }
        for ((key, value) in note.metadata.customProperties) {
            sb.appendLine("prop_${key}: ${escapeFrontmatterValue(value)}")
        }
        sb.appendLine("---")
        sb.append(note.content)
        return sb.toString()
    }

    /**
     * Deserializes frontmatter Markdown into a VaultNote.
     */
    fun deserializeFromMarkdown(
        rawMarkdown: String,
        defaultId: String,
        defaultFolder: String
    ): VaultNote {
        val matcher = FRONTMATTER_PATTERN.matcher(rawMarkdown)

        if (!matcher.find()) {
            // No frontmatter present: treat entire content as body
            val links = extractLinks(rawMarkdown)
            val title = rawMarkdown.lineSequence().firstOrNull { it.isNotBlank() }?.removePrefix("#")?.trim() ?: defaultId
            val metadata = VaultNoteMetadata(
                id = defaultId,
                type = VaultNoteType.MEMORY,
                title = title,
                links = links
            )
            return VaultNote(
                id = defaultId,
                folder = defaultFolder,
                title = title,
                content = rawMarkdown,
                type = VaultNoteType.MEMORY,
                metadata = metadata,
                links = links
            )
        }

        val frontmatterBlock = matcher.group(1) ?: ""
        val bodyContent = matcher.group(2) ?: ""

        val props = parseSimpleYaml(frontmatterBlock)

        val id = props["id"] ?: defaultId
        val typeStr = props["type"] ?: "MEMORY"
        val type = runCatching { VaultNoteType.valueOf(typeStr.uppercase()) }.getOrDefault(VaultNoteType.MEMORY)
        val title = props["title"] ?: bodyContent.lineSequence().firstOrNull { it.isNotBlank() }?.removePrefix("#")?.trim() ?: id
        val folder = props["folder"] ?: defaultFolder
        val createdAt = props["created"]?.toLongOrNull() ?: System.currentTimeMillis()
        val updatedAt = props["updated"]?.toLongOrNull() ?: System.currentTimeMillis()
        val version = props["version"]?.toIntOrNull() ?: 1
        val status = props["status"] ?: "active"
        val conflictStr = props["conflict"] ?: "CONSISTENT"
        val conflictStatus = runCatching { VaultConflictStatus.valueOf(conflictStr.uppercase()) }.getOrDefault(VaultConflictStatus.CONSISTENT)
        val project = props["project"]
        val tags = props["_tags_list"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

        val customProps = mutableMapOf<String, String>()
        for ((k, v) in props) {
            if (k.startsWith("prop_")) {
                customProps[k.removePrefix("prop_")] = v
            }
        }

        val links = extractLinks(bodyContent)

        val metadata = VaultNoteMetadata(
            id = id,
            type = type,
            title = title,
            createdAt = createdAt,
            updatedAt = updatedAt,
            status = status,
            project = project,
            tags = tags,
            links = links,
            version = version,
            customProperties = customProps
        )

        val provenance = VaultProvenance(
            source = "vault-file",
            author = props["author"] ?: "user",
            actor = props["actor"] ?: "USER",
            timestamp = updatedAt,
            version = version,
            model = props["model"],
            workflow = props["workflow"]
        )

        return VaultNote(
            id = id,
            folder = folder,
            title = title,
            content = bodyContent,
            type = type,
            metadata = metadata,
            links = links,
            conflictStatus = conflictStatus,
            provenance = provenance,
            version = version,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun escapeFrontmatterValue(value: String): String {
        return if (value.contains(":") || value.contains("#") || value.contains("\n")) {
            "\"" + value.replace("\"", "\\\"") + "\""
        } else {
            value
        }
    }

    private fun parseSimpleYaml(yaml: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val tagList = mutableListOf<String>()
        var inTags = false

        for (rawLine in yaml.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            if (line.startsWith("tags:")) {
                inTags = true
                continue
            }

            if (inTags) {
                if (line.startsWith("- ")) {
                    tagList.add(line.removePrefix("- ").trim().trim('"', '\''))
                    continue
                } else if (!line.startsWith("-")) {
                    inTags = false
                }
            }

            val colonIdx = line.indexOf(':')
            if (colonIdx > 0) {
                val key = line.substring(0, colonIdx).trim()
                val rawVal = line.substring(colonIdx + 1).trim()
                val cleanVal = rawVal.removeSurrounding("\"").removeSurrounding("'")
                result[key] = cleanVal
            }
        }

        if (tagList.isNotEmpty()) {
            result["_tags_list"] = tagList.joinToString(",")
        }

        return result
    }
}

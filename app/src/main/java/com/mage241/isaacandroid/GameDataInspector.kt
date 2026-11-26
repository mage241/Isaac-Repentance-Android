package com.mage241.isaacandroid

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.util.ArrayDeque

data class GameDataReport(
    val entriesVisited: Int,
    val resourceRootFound: Boolean,
    val hasEntitiesXml: Boolean,
    val hasGraphics: Boolean,
    val hasRooms: Boolean,
    val hasAudio: Boolean,
    val extensionCounts: Map<String, Int>,
    val truncated: Boolean
) {
    val minimumDataPresent: Boolean
        get() = resourceRootFound && hasEntitiesXml && hasGraphics && hasRooms

    fun summary(): String = buildString {
        append(if (minimumDataPresent) "Resource structure detected" else "Resource structure incomplete")
        append("\nEntries checked: ").append(entriesVisited)
        append("\nentities2.xml: ").append(if (hasEntitiesXml) "found" else "missing")
        append("\ngfx: ").append(if (hasGraphics) "found" else "missing")
        append("\nrooms: ").append(if (hasRooms) "found" else "missing")
        append("\naudio folders: ").append(if (hasAudio) "found" else "missing")
        if (truncated) append("\nScan stopped at the safety limit.")
        append("\nThis is a structure check, not proof of full version compatibility.")
    }
}

/**
 * Bounded, read-only SAF scanner. A resources root is identified by its actual
 * game layout (gfx plus rooms/XML), not by its directory name. This supports
 * selecting either the resources directory itself or a parent game folder.
 */
class GameDataInspector(context: Context) {
    private val appContext = context.applicationContext

    fun inspect(treeUri: Uri, maxEntries: Int = 30_000, maxDepth: Int = 12): GameDataReport {
        val selected = DocumentFile.fromTreeUri(appContext, treeUri)
            ?: return GameDataReport(0, false, false, false, false, false, emptyMap(), false)

        data class Pending(val node: DocumentFile, val depth: Int, val relativePath: String)
        val queue = ArrayDeque<Pending>()
        queue.add(Pending(selected, 0, ""))
        val extensions = mutableMapOf<String, Int>()
        var visited = 0
        var resourceRoot: DocumentFile? = null
        var truncated = false

        fun childDirectories(folder: DocumentFile): List<DocumentFile> =
            runCatching { folder.listFiles().filter { it.isDirectory } }.getOrDefault(emptyList())

        fun isResourceRoot(folder: DocumentFile): Boolean {
            val names = runCatching { folder.listFiles().mapNotNull { it.name?.lowercase() }.toSet() }
                .getOrDefault(emptySet())
            return "gfx" in names && ("rooms" in names || "xml" in names)
        }

        // First locate the actual game resources directory. Avoid counting files
        // from unrelated nested folders as if they were part of the game.
        while (queue.isNotEmpty()) {
            if (visited >= maxEntries) {
                truncated = true
                break
            }
            val current = queue.removeFirst()
            visited++
            if (!current.node.isDirectory) continue
            if (isResourceRoot(current.node)) {
                resourceRoot = current.node
                break
            }
            if (current.depth < maxDepth) {
                childDirectories(current.node).forEach { child ->
                    val name = child.name.orEmpty()
                    val path = if (current.relativePath.isEmpty()) name else "${current.relativePath}/$name"
                    queue.add(Pending(child, current.depth + 1, path))
                }
            } else if (childDirectories(current.node).isNotEmpty()) {
                truncated = true
            }
        }

        var entities = false
        var graphics = false
        var rooms = false
        var audio = false
        if (resourceRoot != null) {
            graphics = true // Required by the resource-root predicate above.
            val scan = ArrayDeque<Pending>()
            scan.add(Pending(resourceRoot!!, 0, ""))
            while (scan.isNotEmpty()) {
                if (visited >= maxEntries) {
                    truncated = true
                    break
                }
                val current = scan.removeFirst()
                visited++
                val name = current.node.name.orEmpty()
                val lower = name.lowercase()
                if (current.node.isDirectory) {
                    when (lower) {
                        "rooms" -> rooms = true
                        "sfx", "music" -> audio = true
                    }
                    if (current.depth < maxDepth) {
                        current.node.listFiles().forEach { child ->
                            val childName = child.name.orEmpty()
                            val path = if (current.relativePath.isEmpty()) childName else "${current.relativePath}/$childName"
                            scan.add(Pending(child, current.depth + 1, path))
                        }
                    } else if (runCatching { current.node.listFiles().isNotEmpty() }.getOrDefault(false)) {
                        truncated = true
                    }
                } else {
                    val ext = lower.substringAfterLast('.', "")
                    if (ext.isNotEmpty()) extensions[ext] = (extensions[ext] ?: 0) + 1
                    if (lower == "entities2.xml") entities = true
                }
            }
        }

        return GameDataReport(
            visited, resourceRoot != null, entities, graphics, rooms, audio,
            extensions.toSortedMap(), truncated
        )
    }
}

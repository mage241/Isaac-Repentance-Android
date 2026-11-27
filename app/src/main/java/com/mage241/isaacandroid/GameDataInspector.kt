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
    val hasXmlDirectory: Boolean,
    val hasAudio: Boolean,
    val extensionCounts: Map<String, Int>,
    val truncated: Boolean
) {
    val minimumDataPresent: Boolean
        get() = resourceRootFound && hasEntitiesXml && hasGraphics && (hasRooms || hasXmlDirectory)

    fun summary(): String = buildString {
        append(if (minimumDataPresent) "Resource structure detected" else "Resource structure incomplete")
        append("\nEntries checked: ").append(entriesVisited)
        append("\nentities2.xml: ").append(if (hasEntitiesXml) "found" else "missing")
        append("\ngfx: ").append(if (hasGraphics) "found" else "missing")
        append("\nrooms: ").append(if (hasRooms) "found" else "missing")
        append("\nxml directory: ").append(if (hasXmlDirectory) "found" else "missing")
        append("\naudio folders: ").append(if (hasAudio) "found" else "missing")
        if (truncated) append("\nScan stopped at the safety limit; results may be incomplete.")
        append("\nThis checks folder structure, not game version or full compatibility.")
    }
}

/**
 * Bounded, read-only SAF scanner. It locates the actual resource root before scanning
 * its contents, tolerates providers that fail individual listFiles() calls, and never
 * performs file enumeration on the Android UI thread (call inspect from a worker).
 */
class GameDataInspector(context: Context) {
    private val appContext = context.applicationContext

    fun inspect(treeUri: Uri, maxEntries: Int = 4_000, maxDepth: Int = 8, onProgress: (Int) -> Unit = {}): GameDataReport {
        require(maxEntries > 0) { "maxEntries must be positive" }
        require(maxDepth >= 0) { "maxDepth cannot be negative" }
        val selected = DocumentFile.fromTreeUri(appContext, treeUri)
            ?: return emptyReport()

        // Propagate provider/permission errors instead of silently reporting an
        // inaccessible folder as an empty game-data directory.
        fun children(folder: DocumentFile): List<DocumentFile> =
            folder.listFiles().toList()

        fun isResourceRoot(folder: DocumentFile): Boolean {
            if (!folder.isDirectory) return false
            val names = children(folder).mapNotNull { it.name?.lowercase() }.toSet()
            return "gfx" in names && ("rooms" in names || "xml" in names)
        }

        data class Pending(val node: DocumentFile, val depth: Int)
        val queue = ArrayDeque<Pending>()
        queue.add(Pending(selected, 0))
        var visited = 0
        var resourceRoot: DocumentFile? = null
        var truncated = false

        // Search only directories until the real resources root is found.
        while (queue.isNotEmpty()) {
            if (visited >= maxEntries) {
                truncated = true
                break
            }
            val current = queue.removeFirst()
            visited++
            if (visited == 1 || visited % 10 == 0) onProgress(visited)
            if (!current.node.isDirectory) continue
            if (isResourceRoot(current.node)) {
                resourceRoot = current.node
                break
            }
            if (current.depth < maxDepth) {
                children(current.node).asSequence()
                    .filter { it.isDirectory }
                    .sortedBy {
                        when (it.name.orEmpty().lowercase()) {
                            "resources" -> 0
                            "data", "content" -> 1
                            else -> 2
                        }
                    }
                    .forEach { queue.add(Pending(it, current.depth + 1)) }
            } else if (children(current.node).any { it.isDirectory }) {
                truncated = true
            }
        }

        var entities = false
        var graphics = false
        var rooms = false
        var xmlDirectory = false
        var audio = false
        val extensionCounts = mutableMapOf<String, Int>()

        // Folder selection is a quick validation step, not a full file inventory.
        // Inspect only the resource root and its immediate metadata directories.
        onProgress(visited)
        resourceRoot?.let { root ->
            val rootChildren = children(root)
            graphics = rootChildren.any { it.isDirectory && it.name.equals("gfx", true) }
            rooms = rootChildren.any { it.isDirectory && it.name.equals("rooms", true) }
            val xmlFolder = rootChildren.firstOrNull { it.isDirectory && it.name.equals("xml", true) }
            xmlDirectory = xmlFolder != null
            audio = rootChildren.any {
                it.isDirectory && (it.name.equals("sfx", true) || it.name.equals("music", true))
            }
            entities = rootChildren.any { !it.isDirectory && it.name.equals("entities2.xml", true) }
            if (!entities && xmlFolder != null) {
                entities = children(xmlFolder).any {
                    !it.isDirectory && it.name.equals("entities2.xml", true)
                }
            }
            // Counts are deliberately omitted here. The metadata parser owns
            // expensive recursive enumeration when the user explicitly requests it.
        }

        return GameDataReport(
            visited, resourceRoot != null, entities, graphics, rooms, xmlDirectory,
            audio, extensionCounts.toSortedMap(), truncated
        )
    }


    private fun emptyReport() = GameDataReport(
        0, false, false, false, false, false, false, emptyMap(), false
    )
}

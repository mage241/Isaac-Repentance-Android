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
        append("\\nEntries checked: ").append(entriesVisited)
        append("\\nentities2.xml: ").append(if (hasEntitiesXml) "found" else "missing")
        append("\\ngfx: ").append(if (hasGraphics) "found" else "missing")
        append("\\nrooms: ").append(if (hasRooms) "found" else "missing")
        append("\\naudio folders: ").append(if (hasAudio) "found" else "missing")
        if (truncated) append("\\nScan stopped at the safety limit.")
        append("\\nThis is a structure check, not proof of full version compatibility.")
    }
}

/** Bounded, read-only SAF scanner. It never copies or modifies the selected game files. */
class GameDataInspector(context: Context) {
    private val appContext = context.applicationContext

    fun inspect(treeUri: Uri, maxEntries: Int = 30_000, maxDepth: Int = 12): GameDataReport {
        val root = DocumentFile.fromTreeUri(appContext, treeUri)
            ?: return GameDataReport(0, false, false, false, false, false, emptyMap(), false)

        data class Pending(val node: DocumentFile, val depth: Int, val underResources: Boolean)
        val queue = ArrayDeque<Pending>()
        queue.add(Pending(root, 0, root.name.equals("resources", true)))
        val extensions = mutableMapOf<String, Int>()
        var visited = 0
        var resourceRoot = false
        var entities = false
        var graphics = false
        var rooms = false
        var audio = false
        var truncated = false

        while (queue.isNotEmpty()) {
            if (visited >= maxEntries) {
                truncated = true
                break
            }
            val current = queue.removeFirst()
            visited++
            val name = current.node.name.orEmpty()
            val lower = name.lowercase()
            val inResources = current.underResources || lower == "resources"
            if (lower == "resources") resourceRoot = true

            if (current.node.isDirectory) {
                if (inResources) {
                    when (lower) {
                        "gfx" -> graphics = true
                        "rooms" -> rooms = true
                        "sfx", "music" -> audio = true
                    }
                }
                if (current.depth < maxDepth) {
                    current.node.listFiles().forEach { child ->
                        queue.add(Pending(child, current.depth + 1, inResources))
                    }
                } else if (current.node.listFiles().isNotEmpty()) {
                    truncated = true
                }
            } else {
                val ext = lower.substringAfterLast('.', "")
                if (ext.isNotEmpty()) extensions[ext] = (extensions[ext] ?: 0) + 1
                if (lower == "entities2.xml" && inResources) entities = true
            }
        }

        return GameDataReport(
            visited, resourceRoot, entities, graphics, rooms, audio, extensions.toSortedMap(), truncated
        )
    }
}

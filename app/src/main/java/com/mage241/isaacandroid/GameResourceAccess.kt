package com.mage241.isaacandroid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream
import java.util.ArrayDeque

/**
 * Read-only access to files below a user's selected Repentance resources directory.
 * Paths are normalized and traversal outside resources/ is rejected.
 */
class GameResourceAccess(context: Context, selectedTree: Uri) {
    private val appContext = context.applicationContext
    private val resourcesRoot: DocumentFile = locateResourcesRoot(selectedTree)

    fun open(relativePath: String): InputStream {
        val file = resolve(relativePath)
        return appContext.contentResolver.openInputStream(file.uri)
            ?: throw IllegalStateException("Cannot open resource: $relativePath")
    }

    fun resolve(relativePath: String): DocumentFile {
        val normalized = relativePath.replace('\\', '/')
        require(normalized.isNotBlank() && !normalized.startsWith('/')) { "Resource path must be relative" }
        val parts = normalized.split('/')
        require(parts.none { it.isBlank() || it == "." || it == ".." }) { "Unsafe resource path" }
        var current = resourcesRoot
        for ((index, part) in parts.withIndex()) {
            val next = current.listFiles().firstOrNull { it.name.equals(part, ignoreCase = true) }
                ?: throw IllegalArgumentException("Resource not found: $relativePath")
            if (index < parts.lastIndex && !next.isDirectory) {
                throw IllegalArgumentException("Resource path crosses a file: $relativePath")
            }
            current = next
        }
        require(current.isFile) { "Resource is not a file: $relativePath" }
        return current
    }

    /** Decode a bounded bitmap suitable for later texture upload; never writes to game data. */
    fun decodeBitmap(relativePath: String, maxDimension: Int = 4096): Bitmap {
        require(maxDimension in 64..8192) { "maxDimension must be between 64 and 8192" }
        val file = resolve(relativePath)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(relativePath).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid image: $relativePath" }
        require(bounds.outWidth <= 16_384 && bounds.outHeight <= 16_384) { "Image dimensions exceed safety limit" }

        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension ||
            (bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > 16_777_216L) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return open(relativePath).use { input ->
            BitmapFactory.decodeStream(input, null, options)
                ?: throw IllegalArgumentException("Could not decode image: $relativePath")
        }
    }

    private fun locateResourcesRoot(tree: Uri): DocumentFile {
        val selected = DocumentFile.fromTreeUri(appContext, tree)
            ?: throw IllegalArgumentException("Selected game folder is inaccessible")

        fun hasGameResourceFolders(folder: DocumentFile): Boolean {
            if (!folder.isDirectory) return false
            val names = folder.listFiles().mapNotNull { it.name?.lowercase() }.toSet()
            return "gfx" in names && ("rooms" in names || "xml" in names)
        }

        // The picker may point directly at resources, or at a parent directory.
        // Prefer a verified resources root over the first directory merely named
        // "resources" (some game folders contain unrelated nested resources dirs).
        if (hasGameResourceFolders(selected)) return selected

        data class Node(val file: DocumentFile, val depth: Int)
        val queue = ArrayDeque<Node>()
        queue.add(Node(selected, 0))
        var visited = 0
        var namedResourcesSeen = false
        while (queue.isNotEmpty() && visited < 30_000) {
            val current = queue.removeFirst()
            visited++
            if (!current.file.isDirectory) continue
            val namedResources = current.file.name.equals("resources", true)
            if (namedResources) namedResourcesSeen = true
            if (hasGameResourceFolders(current.file)) return current.file
            if (current.depth < 12) {
                current.file.listFiles().forEach { child ->
                    if (child.isDirectory) queue.add(Node(child, current.depth + 1))
                }
            }
        }
        val detail = if (namedResourcesSeen) {
            "A resources folder was found, but it does not contain the expected gfx plus rooms/XML folders"
        } else {
            "Could not find a Repentance resources folder containing gfx and rooms/XML"
        }
        throw IllegalArgumentException(detail)
    }
}

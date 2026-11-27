package com.mage241.isaacandroid

import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.documentfile.provider.DocumentFile
import org.xmlpull.v1.XmlPullParser
import java.util.ArrayDeque

data class IsaacEntityDefinition(
    val name: String,
    val id: String?,
    val variant: String?,
    val subtype: String?
)

data class IsaacResourceCatalog(
    val entities: List<IsaacEntityDefinition>,
    val animationFiles: Int,
    val animationClips: Int,
    val roomFiles: Int,
    val roomFilesParsed: Int,
    val roomTemplates: Int,
    val roomSpawnStacks: Int,
    val roomEntityEntries: Int,
    val textureFiles: Int,
    val audioFiles: Int,
    val filesVisited: Int,
    val anm2Documents: List<Anm2Document>,
    val roomLibrary: List<StbRoomTemplate>,
    val xmlRecords: List<GameXmlRecord>,
    val truncated: Boolean,
    val warnings: List<String>
) {
    val roomSelectionLibrary: StbRoomLibrary get() = StbRoomLibrary(roomLibrary)
    val entityCatalog: IsaacEntityCatalog get() = IsaacEntityCatalog(entities)
    val xmlCatalog: GameXmlCatalog get() = GameXmlCatalog(xmlRecords)
    val roomAudit: RoomLibraryAudit get() = RoomLibraryAudit.inspect(roomLibrary, entityCatalog)

    fun summary(): String = buildString {
        append("Native resource metadata loaded")
        append("\nEntity definitions: ").append(entities.size)
        append("\nANM2 files / clips inspected: ").append(animationFiles).append(" / ").append(animationClips)
        append("\nDetailed ANM2 documents: ").append(anm2Documents.size)
        val metadata = xmlCatalog
        append("\nGame XML metadata records / source files: ").append(metadata.size)
            .append(" / ").append(metadata.sourceFiles.size)
        append("\nItems / players / stages / item-pool entries: ")
            .append(metadata.items().size).append(" / ").append(metadata.players().size)
            .append(" / ").append(metadata.stages().size).append(" / ").append(metadata.itemPoolEntries().size)
        append("\nAchievements / pocket items: ")
            .append(metadata.achievements().size).append(" / ").append(metadata.pocketItems().size)
        append("\nAnimation layers / sprite sheets: ").append(anm2Documents.sumOf { it.layers.size })
            .append(" / ").append(anm2Documents.sumOf { it.spriteSheets.size })
        append("\nSTB room files parsed: ").append(roomFilesParsed).append(" / ").append(roomFiles)
        append("\nRoom templates / spawn stacks / entity entries: ")
            .append(roomTemplates).append(" / ").append(roomSpawnStacks).append(" / ").append(roomEntityEntries)
        append("\nRoom templates retained for generation: ").append(roomLibrary.size)
        append("\nTemplates failing shape/door validation: ")
            .append(roomLibrary.count { !RoomShapeCatalog.validate(it).isValid })
        append("\nPNG textures: ").append(textureFiles)
        append("\nAudio files: ").append(audioFiles)
        append("\nFiles visited: ").append(filesVisited)
        if (truncated) append("\nScan reached its safety limit.")
        if (warnings.isNotEmpty()) append("\nWarnings: ").append(warnings.take(3).joinToString("; "))
        append("\nSTB room templates are decoded; full room rendering and floor generation are still pending.")
    }
}

/** Read-only parser for selected game resources. It does not extract or upload game assets. */
class IsaacResourceLoader(context: Context) {
    private val appContext = context.applicationContext
    private data class Node(val file: DocumentFile, val depth: Int, val relativePath: String)
    private companion object {
        const val MAX_RETAINED_ROOM_TEMPLATES = 2_000
        const val MAX_RETAINED_XML_RECORDS = 25_000
        val CONFIG_XML_FILES = setOf(
            "items.xml", "players.xml", "stages.xml", "challenges.xml", "achievements.xml",
            "itempools.xml", "pocketitems.xml", "wisps.xml", "costumes2.xml", "curses.xml",
            "bosspools.xml", "minibosses.xml", "ambush.xml", "backdrops.xml", "playerforms.xml",
            "locusts.xml", "items_metadata.xml", "recipes.xml", "sounds.xml", "music.xml",
            "bombcostumes.xml", "fxlayers.xml", "bossoverlays.xml", "bossportraits.xml",
            "info_display.xml", "seedmenu.xml", "giantbook.xml", "babies.xml", "cutscenes.xml",
            "translations.xml", "preload.xml", "bosscolors.xml", "nightmares.xml"
        )
    }

    fun load(treeUri: Uri, maxFiles: Int = 1_500, maxDepth: Int = 8, onProgress: (String, Int) -> Unit = { _, _ -> }): IsaacResourceCatalog {
        val selected = DocumentFile.fromTreeUri(appContext, treeUri)
            ?: throw IllegalArgumentException("Selected game folder is no longer accessible")
        val resources = findResourcesDirectory(selected, maxFiles, maxDepth) { count -> onProgress("Locating resources folder…", count) }
            ?: throw IllegalArgumentException("Could not find a resources folder")
        val queue = ArrayDeque<Node>()
        queue.add(Node(resources, 0, ""))
        val entities = mutableListOf<IsaacEntityDefinition>()
        val warnings = mutableListOf<String>()
        val anm2Documents = mutableListOf<Anm2Document>()
        val roomLibrary = mutableListOf<StbRoomTemplate>()
        val xmlRecords = mutableListOf<GameXmlRecord>()
        var visited = 0
        var anm2Files = 0
        var animationClips = 0
        var roomFiles = 0
        var roomFilesParsed = 0
        var roomTemplates = 0
        var roomSpawnStacks = 0
        var roomEntityEntries = 0
        var textureFiles = 0
        var audioFiles = 0
        var truncated = false

        while (queue.isNotEmpty()) {
            if (visited >= maxFiles) {
                truncated = true
                break
            }
            val current = queue.removeFirst()
            visited++
            if (visited == 1 || visited % 10 == 0) onProgress("Parsing resource files…", visited)
            if (current.file.isDirectory) {
                if (current.depth < maxDepth) {
                    listChildren(current.file)
                        .sortedWith(
                            compareBy<DocumentFile>(
                                { if (it.isDirectory) 0 else 1 },
                                {
                                    when (it.name.orEmpty().lowercase()) {
                                        "xml" -> 0
                                        "rooms" -> 1
                                        "gfx" -> 2
                                        else -> 3
                                    }
                                },
                                {
                                    when (it.name.orEmpty().substringAfterLast('.', "").lowercase()) {
                                        "xml" -> 0
                                        "stb" -> 1
                                        "anm2" -> 2
                                        "png" -> 3
                                        else -> 4
                                    }
                                }
                            )
                        )
                        .forEach { child ->
                            val childName = child.name.orEmpty()
                            val childPath = if (current.relativePath.isEmpty()) childName else "${current.relativePath}/$childName"
                            queue.add(Node(child, current.depth + 1, childPath))
                        }
                } else if (listChildren(current.file).isNotEmpty()) {
                    truncated = true
                }
                continue
            }

            when (current.file.name.orEmpty().substringAfterLast('.', "").lowercase()) {
                "xml" -> {
                    val xmlName = current.file.name.orEmpty().lowercase()
                    if (xmlName == "entities2.xml") {
                        runCatching { parseXml(current.file) { parser ->
                            if (parser.name.equals("entity", true) && entities.size < 10_000) {
                                val name = parser.getAttributeValue(null, "name").orEmpty()
                                if (name.isNotBlank()) {
                                    entities.add(
                                        IsaacEntityDefinition(
                                            name,
                                            parser.getAttributeValue(null, "id"),
                                            parser.getAttributeValue(null, "variant"),
                                            parser.getAttributeValue(null, "subtype")
                                        )
                                    )
                                }
                            }
                        } }.onFailure { warnings.add("entities2.xml: ${it.message ?: "parse error"}") }
                    } else if (xmlName in CONFIG_XML_FILES && xmlRecords.size < MAX_RETAINED_XML_RECORDS) {
                        runCatching {
                            val input = appContext.contentResolver.openInputStream(current.file.uri)
                                ?: throw IllegalStateException("Cannot open ${current.file.name}")
                            input.use { stream ->
                                val remaining = MAX_RETAINED_XML_RECORDS - xmlRecords.size
                                xmlRecords.addAll(GameXmlMetadataParser.parse(stream, xmlName).take(remaining))
                            }
                        }.onFailure { warnings.add("$xmlName metadata warning: ${it.message ?: "invalid XML"}") }
                    }
                }
                "anm2" -> {
                    anm2Files++
                    val normalizedPath = current.relativePath.replace('\\', '/').lowercase()
                    val isCorePlayerAnimation = normalizedPath == "gfx/001.000_player.anm2" ||
                        normalizedPath == "gfx/001.001_player2.anm2"
                    if (anm2Documents.size < 8 || isCorePlayerAnimation) {
                        runCatching {
                            val input = appContext.contentResolver.openInputStream(current.file.uri)
                                ?: throw IllegalStateException("Cannot open ${current.file.name}")
                            input.use { stream ->
                                val document = Anm2MetadataParser.parse(stream, current.relativePath)
                                animationClips += document.animations.size
                                anm2Documents.add(document)
                            }
                        }.onFailure { warnings.add("ANM2 parse warning: ${it.message ?: "invalid XML"}") }
                    }
                }
                "stb" -> {
                    roomFiles++
                    if (roomFiles > 100) {
                        truncated = true
                        continue
                    }
                    runCatching {
                        val input = appContext.contentResolver.openInputStream(current.file.uri)
                            ?: throw IllegalStateException("Cannot open " + current.file.name)
                        input.use { stream ->
                            val decoded = StbRoomParser.parse(stream)
                            roomFilesParsed++
                            roomTemplates += decoded.rooms.size
                            val remainingCapacity = MAX_RETAINED_ROOM_TEMPLATES - roomLibrary.size
                            if (remainingCapacity > 0) roomLibrary.addAll(decoded.rooms.take(remainingCapacity).map { it.copy(sourceFile = current.relativePath.replace('\\', '/')) })
                            roomSpawnStacks += decoded.spawnStackCount
                            roomEntityEntries += decoded.entityEntryCount
                        }
                    }.onFailure {
                        warnings.add("STB parse warning (" + current.file.name + "): " + (it.message ?: "invalid room file"))
                    }
                }
                "png" -> textureFiles++
                "ogg", "wav", "mp3" -> audioFiles++
            }
        }

        onProgress("Finishing metadata catalog…", visited)
        if (entities.isEmpty()) warnings.add("No entity definitions were parsed from entities2.xml")
        if (anm2Files > 8) warnings.add("Detailed animation metadata was limited to 8 general ANM2 files plus core player animations")
        if (roomTemplates > roomLibrary.size) warnings.add("Room library retention capped at $MAX_RETAINED_ROOM_TEMPLATES templates to bound memory use")
        return IsaacResourceCatalog(
            entities, anm2Files, animationClips, roomFiles, roomFilesParsed,
            roomTemplates, roomSpawnStacks, roomEntityEntries, textureFiles,
            audioFiles, visited, anm2Documents, roomLibrary.toList(), xmlRecords.toList(), truncated, warnings.distinct()
        )
    }

    // Do not turn storage-provider failures into an empty directory: that made a
    // failed scan look exactly like a folder containing no game data.
    private fun listChildren(folder: DocumentFile): List<DocumentFile> =
        folder.listFiles().toList()

    private fun findResourcesDirectory(root: DocumentFile, maxFiles: Int, maxDepth: Int, onProgress: (Int) -> Unit): DocumentFile? {
        // Repentance and Repentance+ installations can be selected at different
        // directory levels. Never accept an unrelated folder merely because it
        // happens to be named "resources": require the shared game-data layout.
        fun isGameResources(folder: DocumentFile): Boolean {
            if (!folder.isDirectory) return false
            val names = listChildren(folder).mapNotNull { it.name?.lowercase() }.toSet()
            return "gfx" in names && ("rooms" in names || "xml" in names)
        }

        if (isGameResources(root)) return root
        val queue = ArrayDeque<Node>()
        queue.add(Node(root, 0, ""))
        var visitedDirectories = 0
        while (queue.isNotEmpty() && visitedDirectories < maxFiles) {
            val current = queue.removeFirst()
            if (!current.file.isDirectory) continue
            visitedDirectories++
            if (visitedDirectories == 1 || visitedDirectories % 10 == 0) onProgress(visitedDirectories)
            if (isGameResources(current.file)) return current.file
            if (current.depth < maxDepth) {
                // Count directories, not every file in the install folder. The old
                // traversal could exhaust its budget on unrelated files before
                // reaching the actual resources directory.
                listChildren(current.file).asSequence()
                    .filter { it.isDirectory }
                    .sortedBy { child ->
                        when (child.name.orEmpty().lowercase()) {
                            "resources" -> 0
                            "data", "content" -> 1
                            else -> 2
                        }
                    }
                    .forEach { child -> queue.add(Node(child, current.depth + 1, "")) }
            }
        }
        return null
    }

    private inline fun parseXml(file: DocumentFile, onStartTag: (XmlPullParser) -> Unit) {
        val input = appContext.contentResolver.openInputStream(file.uri)
            ?: throw IllegalStateException("Cannot open ${file.name}")
        input.use { stream ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(stream, "UTF-8")
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG) onStartTag(parser)
            }
        }
    }
}

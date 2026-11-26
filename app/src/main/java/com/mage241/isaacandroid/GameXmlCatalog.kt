package com.mage241.isaacandroid

data class GameXmlQuery(
    val sourceFile: String? = null,
    val tag: String? = null,
    val attributes: Map<String, String> = emptyMap()
)

data class GameItemDefinition(
    val id: Int,
    val kind: String,
    val nameKey: String?,
    val descriptionKey: String?,
    val graphics: String?,
    val attributes: Map<String, String>
)

data class GamePlayerDefinition(
    val id: Int,
    val nameKey: String?,
    val skin: String?,
    val attributes: Map<String, String>
)

data class GameStageDefinition(
    val id: Int,
    val nameKey: String?,
    val roomFile: String?,
    val musicId: Int?,
    val backdropId: Int?,
    val attributes: Map<String, String>,
    val rootPath: String? = null
)

data class GameItemPoolEntry(
    val pool: String,
    val itemId: Int,
    val weight: Float?,
    val decreaseBy: Float?,
    val removeOn: Float?
)

data class GameAchievementDefinition(
    val id: Int,
    val text: String?,
    val graphics: String?,
    val attributes: Map<String, String>
)

data class GamePocketItemDefinition(
    val id: Int,
    val kind: String,
    val nameKey: String?,
    val descriptionKey: String?,
    val attributes: Map<String, String>
)

/** Queryable index over XML configuration records retained from the selected game data. */
class GameXmlCatalog(records: List<GameXmlRecord>) {
    private val entries = records.toList()
    val size: Int get() = entries.size
    val sourceFiles: Set<String> get() = entries.mapTo(linkedSetOf()) { it.sourceFile }

    fun find(query: GameXmlQuery = GameXmlQuery()): List<GameXmlRecord> =
        entries.filter { record ->
            (query.sourceFile == null || record.sourceFile.equals(query.sourceFile, ignoreCase = true)) &&
                (query.tag == null || record.tag.equals(query.tag, ignoreCase = true)) &&
                query.attributes.all { (key, value) ->
                    record.attributes.entries.any { it.key.equals(key, true) && it.value == value }
                }
        }

    fun first(query: GameXmlQuery): GameXmlRecord? = find(query).firstOrNull()

    fun items(): List<GameItemDefinition> = find(GameXmlQuery(sourceFile = "items.xml"))
        .mapNotNull { record ->
            val id = record.attributes["id"]?.toIntOrNull() ?: return@mapNotNull null
            GameItemDefinition(
                id, record.tag, record.attributes["name"], record.attributes["description"],
                record.attributes["gfx"], record.attributes
            )
        }

    fun players(): List<GamePlayerDefinition> = find(GameXmlQuery(sourceFile = "players.xml", tag = "player"))
        .mapNotNull { record ->
            val id = record.attributes["id"]?.toIntOrNull() ?: return@mapNotNull null
            GamePlayerDefinition(id, record.attributes["name"], record.attributes["skin"], record.attributes)
        }

    fun stages(): List<GameStageDefinition> = find(GameXmlQuery(sourceFile = "stages.xml", tag = "stage"))
        .mapNotNull { record ->
            val id = record.attributes["id"]?.toIntOrNull() ?: return@mapNotNull null
            val rootKey = if (id in 19..25) "greedroot" else "root"
            val root = record.parentAttributes.entries.firstOrNull { it.key.equals(rootKey, true) }?.value
            GameStageDefinition(
                id, record.attributes["name"], record.attributes["path"],
                record.attributes["music"]?.toIntOrNull(),
                record.attributes["backdrop"]?.toIntOrNull(),
                record.attributes, root
            )
        }

    fun roomsForStage(stageId: Int, roomLibrary: StbRoomLibrary, includeSpecialRooms: Boolean = true): List<StbRoomTemplate> {
        val stage = stages().firstOrNull { it.id == stageId } ?: return emptyList()
        val fileName = stage.roomFile?.substringAfterLast('/')?.substringBeforeLast('.')?.plus(".stb")
            ?: return emptyList()
        val root = stage.rootPath?.replace('\\', '/')?.trimStart('/')?.let {
            if (it.endsWith('/')) it else "$it/"
        } ?: "rooms/"
        val stageRooms = roomLibrary.matching(RoomTemplateQuery(sourceFile = root + fileName))
        if (!includeSpecialRooms || fileName.equals("00.special rooms.stb", true)) return stageRooms
        return stageRooms + roomLibrary.matching(RoomTemplateQuery(sourceFile = root + "00.special rooms.stb"))
    }

    fun achievements(): List<GameAchievementDefinition> =
        find(GameXmlQuery(sourceFile = "achievements.xml", tag = "achievement")).mapNotNull { record ->
            val id = record.attributes["id"]?.toIntOrNull() ?: return@mapNotNull null
            GameAchievementDefinition(id, record.attributes["text"], record.attributes["gfx"], record.attributes)
        }

    fun pocketItems(): List<GamePocketItemDefinition> =
        find(GameXmlQuery(sourceFile = "pocketitems.xml")).mapNotNull { record ->
            val id = record.attributes["id"]?.toIntOrNull() ?: return@mapNotNull null
            GamePocketItemDefinition(
                id, record.tag, record.attributes["name"], record.attributes["description"], record.attributes
            )
        }

    fun itemPoolEntries(): List<GameItemPoolEntry> =
        find(GameXmlQuery(sourceFile = "itempools.xml", tag = "Item")).mapNotNull { record ->
            val itemId = record.attributes["Id"]?.toIntOrNull() ?: return@mapNotNull null
            val pool = record.parentAttributes.entries.firstOrNull { it.key.equals("Name", true) }?.value
                ?: return@mapNotNull null
            GameItemPoolEntry(
                pool, itemId, record.attributes["Weight"]?.toFloatOrNull(),
                record.attributes["DecreaseBy"]?.toFloatOrNull(),
                record.attributes["RemoveOn"]?.toFloatOrNull()
            )
        }
}

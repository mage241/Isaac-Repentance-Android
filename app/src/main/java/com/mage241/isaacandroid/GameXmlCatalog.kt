package com.mage241.isaacandroid

data class GameXmlQuery(
    val sourceFile: String? = null,
    val tag: String? = null,
    val attributes: Map<String, String> = emptyMap()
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
}

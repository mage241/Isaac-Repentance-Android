package com.mage241.isaacandroid

import java.util.Random

/** Optional metadata constraints used when choosing a room from the user's decoded STB library. */
data class RoomTemplateQuery(
    val sourceFile: String? = null,
    val type: Long? = null,
    val variant: Long? = null,
    val subtype: Long? = null,
    val difficulty: Int? = null,
    val shape: Int? = null,
    val minWidth: Int? = null,
    val maxWidth: Int? = null,
    val minHeight: Int? = null,
    val maxHeight: Int? = null
)

/**
 * Weighted, deterministic selection over decoded game room templates.
 *
 * The class deliberately does not invent room geometry or door rules: those are preserved
 * exactly as parsed and can be interpreted by a later floor-layout layer.
 */
class StbRoomLibrary(templates: List<StbRoomTemplate>) {
    private val rooms = templates.toList()

    val size: Int get() = rooms.size

    fun matching(query: RoomTemplateQuery = RoomTemplateQuery()): List<StbRoomTemplate> =
        rooms.filter { room ->
            (query.sourceFile == null || room.sourceFile.equals(query.sourceFile, ignoreCase = true)) &&
                (query.type == null || room.type == query.type) &&
                (query.variant == null || room.variant == query.variant) &&
                (query.subtype == null || room.subtype == query.subtype) &&
                (query.difficulty == null || room.difficulty == query.difficulty) &&
                (query.shape == null || room.shape == query.shape) &&
                (query.minWidth == null || room.width >= query.minWidth) &&
                (query.maxWidth == null || room.width <= query.maxWidth) &&
                (query.minHeight == null || room.height >= query.minHeight) &&
                (query.maxHeight == null || room.height <= query.maxHeight)
        }

    fun choose(query: RoomTemplateQuery = RoomTemplateQuery(), random: Random): StbRoomTemplate? =
        chooseWeighted(matching(query), random) { it.weight }

    fun chooseSpawnEntry(stack: StbSpawnStack, random: Random): StbEntityEntry? =
        chooseWeighted(stack.entities, random) { it.weight }

    private fun <T> chooseWeighted(items: List<T>, random: Random, weight: (T) -> Float): T? {
        if (items.isEmpty()) return null
        val total = items.sumOf { weight(it).toDouble().coerceAtLeast(0.0) }
        if (total <= 0.0 || !total.isFinite()) return items[random.nextInt(items.size)]

        var needle = random.nextDouble() * total
        for (item in items) {
            needle -= weight(item).toDouble().coerceAtLeast(0.0)
            if (needle < 0.0) return item
        }
        return items.last()
    }
}

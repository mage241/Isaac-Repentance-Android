package com.mage241.isaacandroid

/** Aggregate validation results for the imported room library. */
data class RoomLibraryAudit(
    val totalRooms: Int,
    val validShapeRooms: Int,
    val invalidShapeRooms: Int,
    val roomsWithSpawns: Int,
    val totalSpawnStacks: Int,
    val totalSpawnEntries: Int,
    val exactEntityMatches: Int,
    val variantEntityMatches: Int,
    val typeOnlyEntityMatches: Int,
    val unresolvedEntityEntries: Int
) {
    val resolvedEntityEntries: Int
        get() = exactEntityMatches + variantEntityMatches + typeOnlyEntityMatches

    val resolutionRate: Float
        get() = if (totalSpawnEntries == 0) 1f else resolvedEntityEntries.toFloat() / totalSpawnEntries

    fun summary(): String = buildString {
        append("Room library audit")
        append("\nShape-valid rooms: ").append(validShapeRooms).append(" / ").append(totalRooms)
        append("\nRooms containing spawns: ").append(roomsWithSpawns)
        append("\nSpawn stacks / entries: ").append(totalSpawnStacks).append(" / ").append(totalSpawnEntries)
        append("\nEntity matches (exact / variant / type-only): ")
            .append(exactEntityMatches).append(" / ").append(variantEntityMatches).append(" / ").append(typeOnlyEntityMatches)
        append("\nUnresolved entity entries: ").append(unresolvedEntityEntries)
        append("\nEntity metadata resolution: ").append((resolutionRate * 100f).toInt()).append("%")
    }

    companion object {
        fun inspect(rooms: List<StbRoomTemplate>, entities: IsaacEntityCatalog): RoomLibraryAudit {
            var valid = 0
            var roomsWithSpawns = 0
            var stacks = 0
            var entries = 0
            var exact = 0
            var variant = 0
            var typeOnly = 0
            var unresolved = 0
            rooms.forEach { room ->
                if (RoomShapeCatalog.validate(room).isValid) valid++
                if (room.spawns.isNotEmpty()) roomsWithSpawns++
                stacks += room.spawns.size
                room.spawns.forEach { stack ->
                    stack.entities.forEach { entry ->
                        entries++
                        when (entities.resolve(entry)?.matchLevel) {
                            ResolvedIsaacEntity.MatchLevel.EXACT -> exact++
                            ResolvedIsaacEntity.MatchLevel.TYPE_AND_VARIANT -> variant++
                            ResolvedIsaacEntity.MatchLevel.TYPE_ONLY -> typeOnly++
                            null -> unresolved++
                        }
                    }
                }
            }
            return RoomLibraryAudit(
                rooms.size, valid, rooms.size - valid, roomsWithSpawns, stacks, entries,
                exact, variant, typeOnly, unresolved
            )
        }
    }
}

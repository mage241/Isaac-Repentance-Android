package com.mage241.isaacandroid

import java.util.Random

data class PlannedRoomSpawn(
    val gridX: Int,
    val gridY: Int,
    val entity: ResolvedIsaacEntity,
    val sourceWeight: Float
)

data class RoomSpawnPlan(
    val roomName: String,
    val spawns: List<PlannedRoomSpawn>,
    val unresolvedEntries: Int
)

/**
 * Converts a decoded room's spawn stacks into metadata-backed spawn instructions.
 * Coordinates remain in the original STB room coordinate space; no guessed tile scale,
 * enemy stats, or unsupported entity behavior is introduced here.
 */
class RoomSpawnPlanner(private val entities: IsaacEntityCatalog) {
    fun plan(room: StbRoomTemplate, random: Random): RoomSpawnPlan {
        val planned = ArrayList<PlannedRoomSpawn>()
        var unresolved = 0
        room.spawns.forEach { stack ->
            val selected = StbRoomLibrary(listOf(room)).chooseSpawnEntry(stack, random)
            if (selected == null) return@forEach
            val resolved = entities.resolve(selected)
            if (resolved == null) {
                unresolved++
            } else {
                planned.add(PlannedRoomSpawn(stack.x, stack.y, resolved, selected.weight))
            }
        }
        return RoomSpawnPlan(room.name, planned, unresolved)
    }
}

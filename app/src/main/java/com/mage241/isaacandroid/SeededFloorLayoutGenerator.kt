package com.mage241.isaacandroid

import java.util.Random

enum class CardinalDirection { UP, RIGHT, DOWN, LEFT;
    fun opposite(): CardinalDirection = when (this) {
        UP -> DOWN
        RIGHT -> LEFT
        DOWN -> UP
        LEFT -> RIGHT
    }
    fun offset(): Pair<Int, Int> = when (this) {
        UP -> 0 to -1
        RIGHT -> 1 to 0
        DOWN -> 0 to 1
        LEFT -> -1 to 0
    }
}

/** A placed instance of an original STB room template. Grid coordinates are floor-map cells. */
data class PlacedRoom(
    val id: Int,
    val mapX: Int,
    val mapY: Int,
    val template: StbRoomTemplate,
    val openDoors: Set<CardinalDirection>
)

data class FloorConnection(
    val fromRoomId: Int,
    val toRoomId: Int,
    val direction: CardinalDirection
)

data class GeneratedFloorLayout(
    val seed: Long,
    val rooms: List<PlacedRoom>,
    val connections: List<FloorConnection>
) {
    fun roomAt(x: Int, y: Int): PlacedRoom? = rooms.firstOrNull { it.mapX == x && it.mapY == y }
}

/**
 * Deterministic first-pass floor topology generator.
 *
 * It intentionally places only verified 1x1 STB templates. Multi-cell shapes are excluded until
 * their occupied-cell geometry can be represented without overlapping neighbouring rooms.
 * It does not fabricate room templates, door positions, or spawn contents.
 */
class SeededFloorLayoutGenerator(templates: List<StbRoomTemplate>) {
    private companion object {
        // Isaac's room config identifies the normal room class as 1. Runtime logs
        // identify the canonical Start Room as type 1, variant 2.
        const val ROOM_TYPE_DEFAULT = 1L
        const val START_ROOM_VARIANT = 2L
    }

    private fun hasSupportedGeometry(room: StbRoomTemplate): Boolean {
        val shape = if (room.shape == 0) 1 else room.shape
        return shape == 1 && room.width == 13 && room.height == 7 &&
            RoomShapeCatalog.validate(room).isValid &&
            room.doors.any { it.exists && directionFor(it) != null }
    }

    private val startCandidates = templates.filter { room ->
        room.type == ROOM_TYPE_DEFAULT &&
            room.variant == START_ROOM_VARIANT &&
            hasSupportedGeometry(room) &&
            room.spawns.none { stack -> stack.entities.isNotEmpty() }
    }

    // The ordinary-room pool must never contain special rooms or the Start Room.
    private val candidates = templates.filter { room ->
        room.type == ROOM_TYPE_DEFAULT &&
            room.variant != START_ROOM_VARIANT &&
            hasSupportedGeometry(room)
    }

    fun generate(seed: Long, targetRoomCount: Int = 9): GeneratedFloorLayout {
        require(targetRoomCount in 2..24) { "Floor room count must be between 2 and 24" }
        require(startCandidates.isNotEmpty()) {
            "No empty Start Room template (type=1, variant=2) with supported 1x1 geometry was found"
        }
        require(candidates.isNotEmpty()) {
            "No ordinary ROOM_DEFAULT templates with supported 1x1 geometry were found"
        }

        val random = Random(seed)
        val rooms = linkedMapOf<Pair<Int, Int>, PlacedRoom>()
        val connections = mutableListOf<FloorConnection>()
        val first = chooseWeighted(startCandidates, random) ?: error("No eligible Start Room template")
        val start = PlacedRoom(0, 0, 0, first, enabledDoors(first))
        rooms[0 to 0] = start

        while (rooms.size < targetRoomCount) {
            val frontier = rooms.values.flatMap { room ->
                room.openDoors.mapNotNull { direction ->
                    val (dx, dy) = direction.offset()
                    val x = room.mapX + dx
                    val y = room.mapY + dy
                    if (x to y in rooms || hasOtherAdjacentRoom(x, y, room.id, rooms.values)) null
                    else Triple(room, direction, x to y)
                }
            }.shuffled(random)
            var placed = false

            for ((parent, direction, position) in frontier) {
                val template = chooseTemplate(random, setOf(direction.opposite()))
                if (template != null) {
                    val child = PlacedRoom(
                        rooms.size, position.first, position.second, template, enabledDoors(template)
                    )
                    rooms[position] = child
                    connections += FloorConnection(parent.id, child.id, direction)
                    placed = true
                    break
                }
            }
            if (!placed) break
        }

        check(rooms.size >= 2) { "The available STB templates cannot form a connected floor" }
        return GeneratedFloorLayout(seed, rooms.values.toList(), connections.toList())
    }

    private fun hasOtherAdjacentRoom(
        x: Int,
        y: Int,
        parentId: Int,
        existing: Collection<PlacedRoom>
    ): Boolean = existing.any { other ->
        other.id != parentId && kotlin.math.abs(other.mapX - x) + kotlin.math.abs(other.mapY - y) == 1
    }

    private fun chooseWeighted(templates: List<StbRoomTemplate>, random: Random): StbRoomTemplate? {
        if (templates.isEmpty()) return null
        val total = templates.sumOf { it.weight.toDouble().coerceAtLeast(0.0) }
        if (total <= 0.0 || !total.isFinite()) return templates[random.nextInt(templates.size)]
        var pick = random.nextDouble() * total
        for (room in templates) {
            pick -= room.weight.toDouble().coerceAtLeast(0.0)
            if (pick < 0.0) return room
        }
        return templates.last()
    }

    private fun chooseTemplate(random: Random, requiredDoor: Set<CardinalDirection>): StbRoomTemplate? {
        val eligible = candidates.filter { enabledDoors(it).containsAll(requiredDoor) }
        if (eligible.isEmpty()) return null
        val total = eligible.sumOf { it.weight.toDouble().coerceAtLeast(0.0) }
        if (total <= 0.0 || !total.isFinite()) return eligible[random.nextInt(eligible.size)]
        var pick = random.nextDouble() * total
        for (room in eligible) {
            pick -= room.weight.toDouble().coerceAtLeast(0.0)
            if (pick < 0.0) return room
        }
        return eligible.last()
    }

    private fun enabledDoors(room: StbRoomTemplate): Set<CardinalDirection> =
        room.doors.filter { it.exists }.mapNotNullTo(linkedSetOf(), ::directionFor)

    private fun directionFor(door: StbDoor): CardinalDirection? = when {
        door.x == 6 && door.y == -1 -> CardinalDirection.UP
        door.x == 13 && door.y == 3 -> CardinalDirection.RIGHT
        door.x == 6 && door.y == 7 -> CardinalDirection.DOWN
        door.x == -1 && door.y == 3 -> CardinalDirection.LEFT
        else -> null
    }
}

package com.mage241.isaacandroid

data class RoomGridCoordinate(val x: Int, val y: Int)

data class RoomShapeDefinition(
    val id: Int,
    val gridWidth: Int,
    val gridHeight: Int,
    val validDoorCoordinates: Set<RoomGridCoordinate>
) {
    val serializedWidth: Int get() = gridWidth - 2
    val serializedHeight: Int get() = gridHeight - 2
}

/** Geometry catalog based on the room editor's Repentance shape definitions. */
object RoomShapeCatalog {
    private fun coords(vararg pairs: Pair<Int, Int>) =
        pairs.mapTo(linkedSetOf()) { RoomGridCoordinate(it.first, it.second) }

    private val definitions = listOf(
        RoomShapeDefinition(1, 15, 9, coords(6 to -1, -1 to 3, 13 to 3, 6 to 7)),
        RoomShapeDefinition(2, 15, 9, coords(-1 to 3, 13 to 3)),
        RoomShapeDefinition(3, 15, 9, coords(6 to -1, 6 to 7)),
        RoomShapeDefinition(4, 15, 16, coords(6 to -1, 13 to 3, -1 to 3, 13 to 10, -1 to 10, 6 to 14)),
        RoomShapeDefinition(5, 15, 16, coords(6 to -1, 6 to 14)),
        RoomShapeDefinition(6, 28, 9, coords(6 to -1, -1 to 3, 6 to 7, 19 to 7, 26 to 3, 19 to -1)),
        RoomShapeDefinition(7, 28, 9, coords(-1 to 3, 26 to 3)),
        RoomShapeDefinition(8, 28, 16, coords(6 to -1, -1 to 3, -1 to 10, 19 to -1, 6 to 14, 19 to 14, 26 to 3, 26 to 10)),
        RoomShapeDefinition(9, 28, 16, coords(19 to -1, 26 to 3, 6 to 14, 19 to 14, 12 to 3, -1 to 10, 26 to 10, 6 to 6)),
        RoomShapeDefinition(10, 28, 16, coords(-1 to 3, 13 to 3, 6 to -1, 19 to 6, 6 to 14, 19 to 14, -1 to 10, 26 to 10)),
        RoomShapeDefinition(11, 28, 16, coords(-1 to 3, 6 to 7, 6 to -1, 12 to 10, 19 to -1, 26 to 3, 19 to 14, 26 to 10)),
        RoomShapeDefinition(12, 28, 16, coords(-1 to 3, 6 to -1, 19 to -1, 13 to 10, 26 to 3, 6 to 14, -1 to 10, 19 to 7))
    ).associateBy { it.id }

    fun get(shapeId: Int): RoomShapeDefinition? = definitions[shapeId]
    fun all(): List<RoomShapeDefinition> = definitions.values.sortedBy { it.id }

    fun validate(room: StbRoomTemplate): RoomShapeValidation {
        val effectiveShape = if (room.shape == 0) 1 else room.shape
        val definition = get(effectiveShape)
            ?: return RoomShapeValidation(false, false, emptyList(), "Unknown room shape $effectiveShape")
        val dimensionsMatch = room.width == definition.serializedWidth &&
            room.height == definition.serializedHeight
        val invalidDoors = room.doors.filter { it.exists }.filter {
            RoomGridCoordinate(it.x, it.y) !in definition.validDoorCoordinates
        }
        return RoomShapeValidation(
            dimensionsMatch,
            invalidDoors.isEmpty(),
            invalidDoors,
            when {
                !dimensionsMatch -> "Stored dimensions ${room.width}x${room.height} do not match shape $effectiveShape"
                invalidDoors.isNotEmpty() -> "${invalidDoors.size} enabled door coordinate(s) do not match shape $effectiveShape"
                else -> null
            }
        )
    }
}

data class RoomShapeValidation(
    val dimensionsMatch: Boolean,
    val doorsMatchShape: Boolean,
    val invalidDoors: List<StbDoor>,
    val warning: String?
) {
    val isValid: Boolean get() = dimensionsMatch && doorsMatchShape
}

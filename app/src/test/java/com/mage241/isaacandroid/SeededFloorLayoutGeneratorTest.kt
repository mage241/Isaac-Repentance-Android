package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeededFloorLayoutGeneratorTest {
    private fun template(name: String, weight: Float = 1f) = StbRoomTemplate(
        type = 1, variant = 0, subtype = 0, difficulty = 0, name = name,
        weight = weight, width = 13, height = 7, shape = 1,
        doors = listOf(
            StbDoor(6, -1, true), StbDoor(13, 3, true),
            StbDoor(6, 7, true), StbDoor(-1, 3, true)
        ),
        spawns = emptyList(),
        sourceFile = "gfx/rooms/basement.stb"
    )

    @Test fun sameSeedProducesSameLayout() {
        val generator = SeededFloorLayoutGenerator(listOf(template("A"), template("B", 2f)))
        val first = generator.generate(123456L, 8)
        val second = generator.generate(123456L, 8)

        assertEquals(first.rooms.map { Triple(it.mapX, it.mapY, it.template.name) },
            second.rooms.map { Triple(it.mapX, it.mapY, it.template.name) })
        assertEquals(first.connections, second.connections)
    }

    @Test fun layoutIsConnectedAndEveryConnectionHasMatchingDoors() {
        val layout = SeededFloorLayoutGenerator(listOf(template("all-doors"))).generate(99L, 10)
        assertEquals(10, layout.rooms.size)
        assertEquals(layout.rooms.size - 1, layout.connections.size)

        val byId = layout.rooms.associateBy { it.id }
        layout.connections.forEach { edge ->
            val from = byId.getValue(edge.fromRoomId)
            val to = byId.getValue(edge.toRoomId)
            assertTrue(edge.direction in from.openDoors)
            assertTrue(edge.direction.opposite() in to.openDoors)
            val (dx, dy) = edge.direction.offset()
            assertEquals(from.mapX + dx, to.mapX)
            assertEquals(from.mapY + dy, to.mapY)
        }
    }

    @Test fun rejectsLibraryWithoutCompatibleOriginalTemplates() {
        val invalid = template("bad").copy(width = 12)
        val error = runCatching { SeededFloorLayoutGenerator(listOf(invalid)).generate(1L) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}

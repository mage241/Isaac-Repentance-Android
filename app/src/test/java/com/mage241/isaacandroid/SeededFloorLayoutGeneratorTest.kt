package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeededFloorLayoutGeneratorTest {
    private fun template(
        name: String,
        weight: Float = 1f,
        variant: Long = 0L,
        type: Long = 1L,
        spawns: List<StbSpawnStack> = emptyList()
    ) = StbRoomTemplate(
        type = type, variant = variant, subtype = 0, difficulty = 0, name = name,
        weight = weight, width = 13, height = 7, shape = 1,
        doors = listOf(
            StbDoor(6, -1, true), StbDoor(13, 3, true),
            StbDoor(6, 7, true), StbDoor(-1, 3, true)
        ),
        spawns = spawns,
        sourceFile = "rooms/00.special rooms.stb"
    )

    private fun startRoom(spawns: List<StbSpawnStack> = emptyList()) =
        template("Start Room", variant = 2L, spawns = spawns)

    @Test fun sameSeedProducesSameLayout() {
        val generator = SeededFloorLayoutGenerator(
            listOf(startRoom(), template("A"), template("B", 2f))
        )
        val first = generator.generate(123456L, 8)
        val second = generator.generate(123456L, 8)

        assertEquals(first.rooms.map { Triple(it.mapX, it.mapY, it.template.name) },
            second.rooms.map { Triple(it.mapX, it.mapY, it.template.name) })
        assertEquals(first.connections, second.connections)
    }

    @Test fun firstRoomMustBeTheCanonicalEmptyStartRoom() {
        val layout = SeededFloorLayoutGenerator(
            listOf(template("ordinary"), startRoom(), template("shop", type = 2L))
        ).generate(7L, 3)

        assertEquals("Start Room", layout.rooms.first().template.name)
        assertEquals(1L, layout.rooms.first().template.type)
        assertEquals(2L, layout.rooms.first().template.variant)
        assertTrue(layout.rooms.first().template.spawns.none { it.entities.isNotEmpty() })
        assertTrue(layout.rooms.drop(1).all { it.template.type == 1L && it.template.variant != 2L })
    }

    @Test fun layoutIsConnectedAndEveryConnectionHasMatchingDoors() {
        val layout = SeededFloorLayoutGenerator(listOf(startRoom(), template("all-doors"))).generate(99L, 10)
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

    @Test fun rejectsLibraryWithoutAnActualStartRoom() {
        val error = runCatching {
            SeededFloorLayoutGenerator(listOf(template("ordinary"))).generate(1L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun rejectsStartRoomContainingEntitySpawns() {
        val occupiedStart = startRoom(
            listOf(StbSpawnStack(6, 3, listOf(StbEntityEntry(10, 0, 0, 1f))))
        )
        val error = runCatching {
            SeededFloorLayoutGenerator(listOf(occupiedStart, template("ordinary"))).generate(1L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun rejectsLibraryWithoutCompatibleOrdinaryTemplates() {
        val invalid = template("bad").copy(width = 12)
        val error = runCatching {
            SeededFloorLayoutGenerator(listOf(startRoom(), invalid)).generate(1L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}

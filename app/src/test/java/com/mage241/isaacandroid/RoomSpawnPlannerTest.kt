package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class RoomSpawnPlannerTest {
    @Test fun plansKnownSpawnEntriesAtOriginalRoomCoordinates() {
        val catalog = IsaacEntityCatalog(listOf(
            IsaacEntityDefinition("Gaper", "10", "0", "0"),
            IsaacEntityDefinition("Fly", "13", "0", "0")
        ))
        val room = StbRoomTemplate(
            type = 1, variant = 0, subtype = 0, difficulty = 1,
            name = "test-room", weight = 1f, width = 2, height = 2, shape = 1,
            doors = emptyList(),
            spawns = listOf(
                StbSpawnStack(3, 4, listOf(StbEntityEntry(10, 0, 0, 1f))),
                StbSpawnStack(-2, 7, listOf(StbEntityEntry(13, 0, 0, 1f))),
                StbSpawnStack(0, 0, listOf(StbEntityEntry(999, 0, 0, 1f)))
            )
        )
        val plan = RoomSpawnPlanner(catalog).plan(room, Random(7))
        assertEquals("test-room", plan.roomName)
        assertEquals(listOf(3, -2), plan.spawns.map { it.gridX })
        assertEquals(listOf(4, 7), plan.spawns.map { it.gridY })
        assertEquals(listOf("Gaper", "Fly"), plan.spawns.map { it.entity.definition.name })
        assertEquals(1, plan.unresolvedEntries)
    }

    @Test fun emptySpawnStacksProduceAnEmptyPlan() {
        val room = StbRoomTemplate(1, 0, 0, 1, "empty", 1f, 1, 1, 1, emptyList(), emptyList())
        val plan = RoomSpawnPlanner(IsaacEntityCatalog(emptyList())).plan(room, Random(1))
        assertEquals(0, plan.spawns.size)
        assertEquals(0, plan.unresolvedEntries)
    }
}

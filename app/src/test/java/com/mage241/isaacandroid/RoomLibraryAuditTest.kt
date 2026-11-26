package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomLibraryAuditTest {
    @Test fun reportsShapeAndEntityResolutionSeparately() {
        val exact = IsaacEntityDefinition("Fly", "13", "0", "0")
        val fallback = IsaacEntityDefinition("Gaper", "10", "1", "0")
        val catalog = IsaacEntityCatalog(listOf(exact, fallback))
        val validRoom = StbRoomTemplate(
            1, 0, 0, 1, "valid", 1f, 13, 7, 1,
            emptyList(),
            listOf(StbSpawnStack(2, 3, listOf(
                StbEntityEntry(13, 0, 0, 1f),
                StbEntityEntry(10, 1, 9, 1f),
                StbEntityEntry(999, 0, 0, 1f)
            )))
        )
        val invalidRoom = validRoom.copy(name = "invalid", shape = 99, spawns = emptyList())
        val audit = RoomLibraryAudit.inspect(listOf(validRoom, invalidRoom), catalog)

        assertEquals(2, audit.totalRooms)
        assertEquals(1, audit.validShapeRooms)
        assertEquals(1, audit.invalidShapeRooms)
        assertEquals(1, audit.roomsWithSpawns)
        assertEquals(1, audit.totalSpawnStacks)
        assertEquals(3, audit.totalSpawnEntries)
        assertEquals(1, audit.exactEntityMatches)
        assertEquals(1, audit.variantEntityMatches)
        assertEquals(1, audit.unresolvedEntityEntries)
        assertEquals(2f / 3f, audit.resolutionRate, 0.0001f)
    }

    @Test fun emptyLibraryHasFullResolutionRateWithoutDivisionByZero() {
        val audit = RoomLibraryAudit.inspect(emptyList(), IsaacEntityCatalog(emptyList()))
        assertEquals(0, audit.totalRooms)
        assertTrue(audit.resolutionRate.isFinite())
        assertEquals(1f, audit.resolutionRate, 0f)
    }
}

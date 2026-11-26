package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomShapeCatalogTest {
    @Test fun includesKnownRoomShapeDimensions() {
        assertEquals(15, RoomShapeCatalog.get(1)?.gridWidth)
        assertEquals(9, RoomShapeCatalog.get(1)?.gridHeight)
        assertEquals(28, RoomShapeCatalog.get(8)?.gridWidth)
        assertEquals(16, RoomShapeCatalog.get(8)?.gridHeight)
        assertEquals(12, RoomShapeCatalog.all().size)
        assertEquals(15, RoomShapeCatalog.get(2)?.gridWidth)
        assertEquals(9, RoomShapeCatalog.get(2)?.gridHeight)
        assertEquals(15, RoomShapeCatalog.get(3)?.gridWidth)
        assertEquals(9, RoomShapeCatalog.get(3)?.gridHeight)
        assertEquals(15, RoomShapeCatalog.get(5)?.gridWidth)
        assertEquals(16, RoomShapeCatalog.get(5)?.gridHeight)
        assertEquals(28, RoomShapeCatalog.get(7)?.gridWidth)
        assertEquals(9, RoomShapeCatalog.get(7)?.gridHeight)
    }

    @Test fun validatesStoredDimensionsAndOffsetDoorCoordinates() {
        val room = StbRoomTemplate(
            1, 0, 0, 5, "one-by-one", 1f, 13, 7, 1,
            listOf(
                StbDoor(6, -1, true), StbDoor(-1, 3, true),
                StbDoor(13, 3, true), StbDoor(6, 7, true)
            ), emptyList()
        )
        assertTrue(RoomShapeCatalog.validate(room).isValid)
        assertEquals(15, room.width + 2)
        assertEquals(9, room.height + 2)
    }

    @Test fun reportsBadDoorCoordinatesWithoutChangingSourceData() {
        val room = StbRoomTemplate(
            1, 0, 0, 5, "bad-door", 1f, 13, 7, 1,
            listOf(StbDoor(2, 2, true), StbDoor(2, 2, false)), emptyList()
        )
        val validation = RoomShapeCatalog.validate(room)
        assertFalse(validation.isValid)
        assertEquals(1, validation.invalidDoors.size)
        assertEquals(2, room.doors.first().x)
    }

    @Test fun preservesEditorFallbackForZeroShape() {
        val room = StbRoomTemplate(1, 0, 0, 5, "legacy", 1f, 13, 7, 0, emptyList(), emptyList())
        assertTrue(RoomShapeCatalog.validate(room).isValid)
        assertEquals(0, room.shape)
    }
}

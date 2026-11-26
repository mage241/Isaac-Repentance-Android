package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Random

class StbRoomLibraryTest {
    private fun room(
        type: Long,
        shape: Int = 1,
        weight: Float = 1f,
        width: Int = 1
    ) = StbRoomTemplate(
        type = type, variant = 0, subtype = 0, difficulty = 1,
        name = "room-$type", weight = weight, width = width, height = 1,
        shape = shape, doors = emptyList(), spawns = emptyList()
    )

    @Test fun queryFiltersByRoomMetadataAndDimensions() {
        val library = StbRoomLibrary(listOf(room(1), room(2, shape = 2, width = 2)))
        assertEquals(listOf("room-2"), library.matching(RoomTemplateQuery(shape = 2, minWidth = 2)).map { it.name })
    }

    @Test fun weightedSelectionIsRepeatableWithSameSeed() {
        val library = StbRoomLibrary(listOf(room(1, weight = 1f), room(2, weight = 4f)))
        val first = library.choose(random = Random(42))?.name
        val second = library.choose(random = Random(42))?.name
        assertEquals(first, second)
    }

    @Test fun emptyMatchingSetReturnsNull() {
        assertNull(StbRoomLibrary(listOf(room(1))).choose(RoomTemplateQuery(type = 99), Random(1)))
    }

    @Test fun zeroWeightsFallBackToUniformChoice() {
        val library = StbRoomLibrary(listOf(room(1, weight = 0f), room(2, weight = 0f)))
        assertEquals("room-2", library.choose(random = Random(0))?.name)
    }

    @Test fun spawnSelectionReturnsNullForEmptyStack() {
        val library = StbRoomLibrary(emptyList())
        assertNull(library.chooseSpawnEntry(StbSpawnStack(0, 0, emptyList()), Random(1)))
    }
}

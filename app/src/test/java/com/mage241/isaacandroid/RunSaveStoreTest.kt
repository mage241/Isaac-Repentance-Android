package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunSaveStoreTest {
    private fun template() = StbRoomTemplate(
        type = 1, variant = 0, subtype = 0, difficulty = 0, name = "Basement room",
        weight = 1f, width = 13, height = 7, shape = 1,
        doors = listOf(
            StbDoor(6, -1, true), StbDoor(13, 3, true),
            StbDoor(6, 7, true), StbDoor(-1, 3, true)
        ),
        spawns = emptyList(),
        sourceFile = "gfx/rooms/basement.stb"
    )

    private fun sample(): NativeRunSave {
        val room = template()
        val layout = GeneratedFloorLayout(
            seed = 987654321L,
            rooms = listOf(
                PlacedRoom(0, 0, 0, room, setOf(CardinalDirection.RIGHT)),
                PlacedRoom(1, 1, 0, room, setOf(CardinalDirection.LEFT))
            ),
            connections = listOf(FloorConnection(0, 1, CardinalDirection.RIGHT))
        )
        return NativeRunSave(
            seed = layout.seed,
            stageId = 1,
            characterId = 0,
            currentRoomId = 1,
            health = 5,
            maxHealth = 6,
            coins = 12,
            keys = 2,
            bombs = 3,
            collectedItemIds = listOf(105, 42),
            layout = layout,
            roomStates = listOf(
                SavedRoomState(0, visited = true, cleared = true),
                SavedRoomState(1, visited = true, cleared = false)
            )
        )
    }

    @Test fun runSaveRoundTripsAgainstOriginalRoomLibrary() {
        val expected = sample()
        val decoded = RunSaveStore.decode(RunSaveStore.encode(expected), listOf(template()))
        assertTrue(decoded is RunSaveResult.Success)
        assertEquals(expected, (decoded as RunSaveResult.Success).save)
    }

    @Test fun missingOriginalRoomTemplateFailsClearly() {
        val result = RunSaveStore.decode(RunSaveStore.encode(sample()), emptyList())
        assertTrue(result is RunSaveResult.Failure)
        assertTrue((result as RunSaveResult.Failure).reason.contains("missing"))
    }

    @Test fun corruptedSaveAndTrailingBytesAreRejected() {
        val bytes = RunSaveStore.encode(sample())
        assertTrue(RunSaveStore.decode(bytes.copyOf().also { it[0] = 0 }, listOf(template())) is RunSaveResult.Failure)
        assertTrue(RunSaveStore.decode(bytes + byteArrayOf(1), listOf(template())) is RunSaveResult.Failure)
    }
}

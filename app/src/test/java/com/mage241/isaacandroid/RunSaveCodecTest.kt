package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunSaveCodecTest {
    private fun sample() = RunSaveSnapshot(
        seed = 0x1234ABCDL,
        characterId = 0,
        stageId = 1,
        currentRoomId = 2,
        playerHealth = 5.5f,
        coins = 7,
        bombs = 3,
        keys = 4,
        inventory = listOf(CollectibleIds.D6, 42),
        rooms = listOf(
            SavedRoom(1, 0, 0, "gfx/rooms/basement.stb", 1, 0, 0, "Start", true, true),
            SavedRoom(2, 1, 0, "gfx/rooms/basement.stb", 1, 1, 0, "Treasure", false, true)
        )
    )

    @Test fun roundTripPreservesSeedLayoutAndPlayerState() {
        val expected = sample()
        val actual = RunSaveCodec.decode(RunSaveCodec.encode(expected))
        assertEquals(expected, actual)
    }

    @Test fun rejectsCorruptHeaderAndTrailingBytes() {
        val encoded = RunSaveCodec.encode(sample())
        val corrupt = encoded.copyOf().also { it[0] = 0 }
        assertTrue(runCatching { RunSaveCodec.decode(corrupt) }.isFailure)
        assertTrue(runCatching { RunSaveCodec.decode(encoded + byteArrayOf(1)) }.isFailure)
    }

    @Test fun rejectsMissingCurrentRoom() {
        val invalid = sample().copy(currentRoomId = 99)
        assertTrue(runCatching { RunSaveCodec.encode(invalid) }.isFailure)
    }
}

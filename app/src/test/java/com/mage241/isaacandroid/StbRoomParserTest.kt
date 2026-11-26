package com.mage241.isaacandroid

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class StbRoomParserTest {
    @Test
    fun decodesRoomDoorsAndSpawnEntries() {
        val decoded = StbRoomParser.parse(ByteArrayInputStream(sampleStb()))
        assertEquals(1, decoded.rooms.size)
        assertEquals(1, decoded.spawnStackCount)
        assertEquals(1, decoded.entityEntryCount)

        val room = decoded.rooms.single()
        assertEquals(1L, room.type)
        assertEquals(12L, room.variant)
        assertEquals(0L, room.subtype)
        assertEquals(1, room.difficulty)
        assertEquals("Test", room.name)
        assertEquals(1.0f, room.weight, 0f)
        assertEquals(11, room.width)
        assertEquals(7, room.height)
        assertEquals(1, room.shape)
        assertEquals(StbDoor(6, 0, true), room.doors.single())

        val spawn = room.spawns.single()
        assertEquals(6, spawn.x)
        assertEquals(3, spawn.y)
        assertEquals(StbEntityEntry(10, 0, 0, 1.0f), spawn.entities.single())
    }

    @Test
    fun rejectsUnsupportedHeader() {
        val bytes = sampleStb()
        bytes[0] = 'X'.code.toByte()
        runCatching { StbRoomParser.parse(ByteArrayInputStream(bytes)) }
            .onSuccess { throw AssertionError("Unsupported header was accepted") }
    }

    @Test
    fun rejectsTrailingBytes() {
        val bytes = sampleStb() + byteArrayOf(0)
        runCatching { StbRoomParser.parse(ByteArrayInputStream(bytes)) }
            .onSuccess { throw AssertionError("Trailing data was accepted") }
    }

    private fun sampleStb(): ByteArray {
        val bytes = ByteBuffer.allocate(57).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("STB1".toByteArray(Charsets.US_ASCII))
        bytes.putInt(1)
        bytes.putInt(1) // type
        bytes.putInt(12) // variant
        bytes.putInt(0) // subtype
        bytes.put(1.toByte()) // difficulty
        bytes.putShort(4.toShort()) // UTF-8 name length
        bytes.put("Test".toByteArray(Charsets.UTF_8))
        bytes.putFloat(1.0f)
        bytes.put(11.toByte()) // stored width
        bytes.put(7.toByte()) // stored height
        bytes.put(1.toByte()) // shape
        bytes.put(1.toByte()) // door count
        bytes.putShort(1.toShort()) // spawn stack count
        bytes.putShort(6.toShort())
        bytes.putShort(0.toShort())
        bytes.put(1.toByte()) // door exists
        bytes.putShort(6.toShort())
        bytes.putShort(3.toShort())
        bytes.put(1.toByte()) // entity count
        bytes.putShort(10.toShort())
        bytes.putShort(0.toShort())
        bytes.putShort(0.toShort())
        bytes.putFloat(1.0f)
        assertEquals(0, bytes.remaining())
        return bytes.array()
    }
}

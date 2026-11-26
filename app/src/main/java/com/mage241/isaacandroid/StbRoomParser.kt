package com.mage241.isaacandroid

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

data class StbDoor(val x: Int, val y: Int, val exists: Boolean)
data class StbEntityEntry(val type: Int, val variant: Int, val subtype: Int, val weight: Float)
data class StbSpawnStack(val x: Int, val y: Int, val entities: List<StbEntityEntry>)
data class StbRoomTemplate(
    val type: Long,
    val variant: Long,
    val subtype: Long,
    val difficulty: Int,
    val name: String,
    val weight: Float,
    val width: Int,
    val height: Int,
    val shape: Int,
    val doors: List<StbDoor>,
    val spawns: List<StbSpawnStack>,
    val sourceFile: String = ""
) {
    /** Full room-editor grid dimensions; STB stores each dimension minus the two outer cells. */
    val gridWidth: Int get() = width + 2
    val gridHeight: Int get() = height + 2
}
data class StbRoomFile(
    val rooms: List<StbRoomTemplate>,
    val spawnStackCount: Int,
    val entityEntryCount: Int
)

/** Bounded, read-only decoder for the game's little-endian STB1 room-library format. */
object StbRoomParser {
    private const val MAX_FILE_BYTES = 64 * 1024 * 1024
    private const val MAX_ROOMS = 100_000
    private const val MAX_NAME_BYTES = 4096
    private const val MAX_DOORS = 16
    private const val MAX_SPAWN_STACKS = 4096
    private const val MAX_ENTRIES_PER_STACK = 32

    fun parse(input: InputStream): StbRoomFile {
        val bytes = readBounded(input)
        require(bytes.size >= 8) { "STB file is shorter than its header" }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4)
        buffer.get(magic)
        require(String(magic, StandardCharsets.US_ASCII) == "STB1") {
            "Unsupported room file header; expected STB1"
        }
        val roomCount = buffer.int.toLong() and 0xFFFF_FFFFL
        require(roomCount <= MAX_ROOMS) { "STB room count exceeds safety limit" }

        val rooms = ArrayList<StbRoomTemplate>(roomCount.toInt())
        var totalStacks = 0
        var totalEntries = 0
        repeat(roomCount.toInt()) {
            requireRemaining(buffer, 15, "room header")
            val type = buffer.int.toLong() and 0xFFFF_FFFFL
            val variant = buffer.int.toLong() and 0xFFFF_FFFFL
            val subtype = buffer.int.toLong() and 0xFFFF_FFFFL
            val difficulty = buffer.get().toInt() and 0xFF
            val nameLength = buffer.short.toInt() and 0xFFFF
            require(nameLength <= MAX_NAME_BYTES) { "STB room name exceeds safety limit" }
            requireRemaining(buffer, nameLength + 10, "room name and metadata")
            val nameBytes = ByteArray(nameLength)
            buffer.get(nameBytes)
            val name = String(nameBytes, StandardCharsets.UTF_8)

            val weight = buffer.float
            val width = buffer.get().toInt() and 0xFF
            val height = buffer.get().toInt() and 0xFF
            val shape = buffer.get().toInt() and 0xFF
            val doorCount = buffer.get().toInt() and 0xFF
            val spawnCount = buffer.short.toInt() and 0xFFFF
            require(weight.isFinite() && weight >= 0f) { "Invalid room weight" }
            require(width in 1..64 && height in 1..64) { "Invalid room dimensions" }
            require(doorCount <= MAX_DOORS) { "Room door count exceeds safety limit" }
            require(spawnCount <= MAX_SPAWN_STACKS) { "Room spawn count exceeds safety limit" }

            val doors = ArrayList<StbDoor>(doorCount)
            repeat(doorCount) {
                requireRemaining(buffer, 5, "door record")
                doors.add(
                    StbDoor(
                        buffer.short.toInt(),
                        buffer.short.toInt(),
                        buffer.get().toInt() != 0
                    )
                )
            }

            val spawns = ArrayList<StbSpawnStack>(spawnCount)
            repeat(spawnCount) {
                requireRemaining(buffer, 5, "spawn stack header")
                val x = buffer.short.toInt()
                val y = buffer.short.toInt()
                val entryCount = buffer.get().toInt() and 0xFF
                require(entryCount <= MAX_ENTRIES_PER_STACK) { "Spawn stack exceeds safety limit" }
                requireRemaining(buffer, entryCount * 10, "spawn entity entries")
                val entries = ArrayList<StbEntityEntry>(entryCount)
                repeat(entryCount) {
                    val entityType = buffer.short.toInt() and 0xFFFF
                    val entityVariant = buffer.short.toInt() and 0xFFFF
                    val entitySubtype = buffer.short.toInt() and 0xFFFF
                    val entityWeight = buffer.float
                    require(entityWeight.isFinite() && entityWeight >= 0f) { "Invalid spawn weight" }
                    entries.add(StbEntityEntry(entityType, entityVariant, entitySubtype, entityWeight))
                }
                spawns.add(StbSpawnStack(x, y, entries))
                totalEntries += entries.size
            }
            totalStacks += spawns.size
            rooms.add(
                StbRoomTemplate(
                    type, variant, subtype, difficulty, name, weight, width, height,
                    shape, doors, spawns
                )
            )
        }

        require(!buffer.hasRemaining()) {
            "STB parser left " + buffer.remaining() + " trailing bytes"
        }
        return StbRoomFile(rooms, totalStacks, totalEntries)
    }

    private fun readBounded(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val count = input.read(chunk)
            if (count < 0) break
            require(output.size().toLong() + count <= MAX_FILE_BYTES) {
                "STB file exceeds 64 MiB safety limit"
            }
            output.write(chunk, 0, count)
        }
        return output.toByteArray()
    }

    private fun requireRemaining(buffer: ByteBuffer, count: Int, section: String) {
        require(count >= 0 && buffer.remaining() >= count) { "Truncated STB $section" }
    }
}

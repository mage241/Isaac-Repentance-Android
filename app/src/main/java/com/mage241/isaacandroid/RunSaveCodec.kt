package com.mage241.isaacandroid

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

data class SavedRoom(
    val id: Int,
    val mapX: Int,
    val mapY: Int,
    val sourceFile: String,
    val type: Long,
    val variant: Long,
    val subtype: Long,
    val name: String,
    val cleared: Boolean,
    val visited: Boolean
)

data class RunSaveSnapshot(
    val seed: Long,
    val characterId: Int,
    val stageId: Int,
    val currentRoomId: Int,
    val playerHealth: Float,
    val coins: Int,
    val bombs: Int,
    val keys: Int,
    val inventory: List<Int>,
    val rooms: List<SavedRoom>
)

/** Versioned, bounded binary save codec. It stores room identity and state, not copyrighted assets. */
object RunSaveCodec {
    private const val MAGIC = 0x49534141 // ISAA
    private const val VERSION = 1
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_ROOMS = 512
    private const val MAX_INVENTORY = 512
    private const val MAX_STRING_BYTES = 4096

    fun encode(save: RunSaveSnapshot): ByteArray {
        require(save.rooms.size in 1..MAX_ROOMS)
        require(save.inventory.size <= MAX_INVENTORY)
        require(save.playerHealth.isFinite() && save.playerHealth >= 0f)
        require(save.coins >= 0 && save.bombs >= 0 && save.keys >= 0)
        require(save.rooms.any { it.id == save.currentRoomId })
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(VERSION)
            out.writeLong(save.seed)
            out.writeInt(save.characterId)
            out.writeInt(save.stageId)
            out.writeInt(save.currentRoomId)
            out.writeFloat(save.playerHealth)
            out.writeInt(save.coins)
            out.writeInt(save.bombs)
            out.writeInt(save.keys)
            out.writeInt(save.inventory.size)
            save.inventory.forEach(out::writeInt)
            out.writeInt(save.rooms.size)
            save.rooms.forEach { room ->
                out.writeInt(room.id)
                out.writeInt(room.mapX)
                out.writeInt(room.mapY)
                writeString(out, room.sourceFile)
                out.writeLong(room.type)
                out.writeLong(room.variant)
                out.writeLong(room.subtype)
                writeString(out, room.name)
                out.writeBoolean(room.cleared)
                out.writeBoolean(room.visited)
            }
        }
        return bytes.toByteArray().also { require(it.size <= MAX_BYTES) }
    }

    fun decode(bytes: ByteArray): RunSaveSnapshot {
        require(bytes.size in 4..MAX_BYTES) { "Invalid save size" }
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == MAGIC) { "Invalid save signature" }
            require(input.readInt() == VERSION) { "Unsupported save version" }
            val seed = input.readLong()
            val character = input.readInt()
            val stage = input.readInt()
            val currentRoom = input.readInt()
            val health = input.readFloat()
            val coins = input.readInt()
            val bombs = input.readInt()
            val keys = input.readInt()
            require(health.isFinite() && health >= 0f)
            require(coins >= 0 && bombs >= 0 && keys >= 0)
            val inventoryCount = input.readInt()
            require(inventoryCount in 0..MAX_INVENTORY)
            val inventory = List(inventoryCount) { input.readInt() }
            val roomCount = input.readInt()
            require(roomCount in 1..MAX_ROOMS)
            val rooms = List(roomCount) {
                SavedRoom(
                    id = input.readInt(),
                    mapX = input.readInt(),
                    mapY = input.readInt(),
                    sourceFile = readString(input),
                    type = input.readLong(),
                    variant = input.readLong(),
                    subtype = input.readLong(),
                    name = readString(input),
                    cleared = input.readBoolean(),
                    visited = input.readBoolean()
                )
            }
            require(input.available() == 0) { "Unexpected trailing save data" }
            require(rooms.map { it.id }.toSet().size == rooms.size) { "Duplicate room IDs" }
            require(rooms.any { it.id == currentRoom }) { "Current room is missing" }
            return RunSaveSnapshot(
                seed, character, stage, currentRoom, health, coins, bombs, keys, inventory, rooms
            )
        }
    }

    private fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        require(bytes.size <= MAX_STRING_BYTES)
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun readString(input: DataInputStream): String {
        val size = input.readInt()
        require(size in 0..MAX_STRING_BYTES)
        val bytes = ByteArray(size)
        input.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }
}

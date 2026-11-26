package com.mage241.isaacandroid

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

data class SavedRoomState(
    val roomId: Int,
    val visited: Boolean,
    val cleared: Boolean
)

data class NativeRunSave(
    val seed: Long,
    val stageId: Int,
    val characterId: Int,
    val currentRoomId: Int,
    val health: Int,
    val maxHealth: Int,
    val coins: Int,
    val keys: Int,
    val bombs: Int,
    val collectedItemIds: List<Int>,
    val layout: GeneratedFloorLayout,
    val roomStates: List<SavedRoomState>
)

sealed class RunSaveResult {
    data class Success(val save: NativeRunSave) : RunSaveResult()
    data class Failure(val reason: String) : RunSaveResult()
}

/**
 * Versioned, bounded binary save codec. The Android caller is responsible for writing the
 * returned bytes into app-private storage. Room templates are resolved against the user's
 * currently selected original STB library when decoding; copyrighted assets are never copied.
 */
object RunSaveStore {
    private const val MAGIC = 0x49534141 // ISAA
    private const val VERSION = 1
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_ROOMS = 256
    private const val MAX_ITEMS = 512
    private const val MAX_PATH_BYTES = 1024

    fun encode(save: NativeRunSave): ByteArray {
        require(save.layout.rooms.size in 1..MAX_ROOMS)
        require(save.collectedItemIds.size <= MAX_ITEMS)
        require(save.roomStates.size <= MAX_ROOMS)
        require(save.currentRoomId in save.layout.rooms.map { it.id })
        validateLayout(save.layout)
        require(save.roomStates.map { it.roomId }.toSet().size == save.roomStates.size)
        require(save.roomStates.all { state -> save.layout.rooms.any { it.id == state.roomId } })
        require(save.health >= 0 && save.maxHealth >= 0 && save.health <= save.maxHealth)
        require(save.coins >= 0 && save.keys >= 0 && save.bombs >= 0)

        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(VERSION)
            out.writeLong(save.seed)
            out.writeInt(save.stageId)
            out.writeInt(save.characterId)
            out.writeInt(save.currentRoomId)
            out.writeInt(save.health)
            out.writeInt(save.maxHealth)
            out.writeInt(save.coins)
            out.writeInt(save.keys)
            out.writeInt(save.bombs)
            out.writeInt(save.collectedItemIds.size)
            save.collectedItemIds.forEach(out::writeInt)
            out.writeInt(save.layout.rooms.size)
            save.layout.rooms.forEach { room ->
                out.writeInt(room.id)
                out.writeInt(room.mapX)
                out.writeInt(room.mapY)
                require(room.template.sourceFile.toByteArray(StandardCharsets.UTF_8).size <= MAX_PATH_BYTES)
                require(!room.template.sourceFile.startsWith("/") && ".." !in room.template.sourceFile.split('/'))
                out.writeUTF(room.template.sourceFile)
                out.writeLong(room.template.type)
                out.writeLong(room.template.variant)
                out.writeLong(room.template.subtype)
                out.writeInt(room.openDoors.fold(0) { bits, direction -> bits or (1 shl direction.ordinal) })
            }
            out.writeInt(save.layout.connections.size)
            save.layout.connections.forEach { edge ->
                out.writeInt(edge.fromRoomId)
                out.writeInt(edge.toRoomId)
                out.writeInt(edge.direction.ordinal)
            }
            out.writeInt(save.roomStates.size)
            save.roomStates.forEach { state ->
                out.writeInt(state.roomId)
                out.writeBoolean(state.visited)
                out.writeBoolean(state.cleared)
            }
        }
        return bytes.toByteArray().also { require(it.size <= MAX_BYTES) { "Run save exceeds size limit" } }
    }

    private fun validateLayout(layout: GeneratedFloorLayout) {
        val rooms = layout.rooms.associateBy { it.id }
        require(rooms.size == layout.rooms.size) { "Duplicate room IDs" }
        require(layout.connections.size == layout.rooms.size - 1) { "Floor graph must be a tree" }
        layout.connections.forEach { edge ->
            val from = rooms[edge.fromRoomId] ?: error("Connection references missing room")
            val to = rooms[edge.toRoomId] ?: error("Connection references missing room")
            require(edge.direction in from.openDoors && edge.direction.opposite() in to.openDoors) {
                "Saved room connection has incompatible doors"
            }
            val (dx, dy) = edge.direction.offset()
            require(to.mapX == from.mapX + dx && to.mapY == from.mapY + dy) {
                "Saved room connection has invalid geometry"
            }
        }
        val visited = mutableSetOf<Int>()
        val queue = java.util.ArrayDeque<Int>()
        queue.add(layout.rooms.first().id)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!visited.add(id)) continue
            layout.connections.forEach { edge ->
                if (edge.fromRoomId == id) queue.add(edge.toRoomId)
                else if (edge.toRoomId == id) queue.add(edge.fromRoomId)
            }
        }
        require(visited.size == layout.rooms.size) { "Saved floor layout is disconnected" }
    }

    fun decode(bytes: ByteArray, roomLibrary: List<StbRoomTemplate>): RunSaveResult = try {
        require(bytes.size in 16..MAX_BYTES) { "Invalid run save size" }
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == MAGIC) { "Invalid run save signature" }
            require(input.readInt() == VERSION) { "Unsupported run save version" }
            val seed = input.readLong()
            val stageId = input.readInt()
            val characterId = input.readInt()
            val currentRoomId = input.readInt()
            val health = input.readInt()
            val maxHealth = input.readInt()
            val coins = input.readInt()
            val keys = input.readInt()
            val bombs = input.readInt()
            require(health in 0..maxHealth && maxHealth <= 99)
            require(coins in 0..999 && keys in 0..99 && bombs in 0..99)

            val itemCount = input.readInt()
            require(itemCount in 0..MAX_ITEMS)
            val items = List(itemCount) { input.readInt() }

            val templateIndex = roomLibrary.associateBy {
                listOf(it.sourceFile, it.type, it.variant, it.subtype).joinToString("|")
            }
            val roomCount = input.readInt()
            require(roomCount in 1..MAX_ROOMS)
            val rooms = List(roomCount) {
                val id = input.readInt()
                val x = input.readInt()
                val y = input.readInt()
                val source = input.readUTF().also { require(it.toByteArray(StandardCharsets.UTF_8).size <= MAX_PATH_BYTES) }
                val type = input.readLong()
                val variant = input.readLong()
                val subtype = input.readLong()
                val bits = input.readInt()
                require(bits and 0xF.inv() == 0)
                val template = templateIndex[listOf(source, type, variant, subtype).joinToString("|")]
                    ?: throw IllegalArgumentException("Required original room template is missing: $source")
                val doors = CardinalDirection.values().filterTo(linkedSetOf()) { bits and (1 shl it.ordinal) != 0 }
                PlacedRoom(id, x, y, template, doors)
            }
            require(rooms.map { it.id }.toSet().size == rooms.size)
            require(rooms.map { it.mapX to it.mapY }.toSet().size == rooms.size)

            val edgeCount = input.readInt()
            require(edgeCount in 0 until MAX_ROOMS)
            val roomIds = rooms.map { it.id }.toSet()
            val edges = List(edgeCount) {
                val from = input.readInt()
                val to = input.readInt()
                val direction = CardinalDirection.values().getOrNull(input.readInt())
                    ?: throw IllegalArgumentException("Invalid room connection direction")
                require(from in roomIds && to in roomIds && from != to)
                FloorConnection(from, to, direction)
            }
            val stateCount = input.readInt()
            require(stateCount in 0..MAX_ROOMS)
            val states = List(stateCount) {
                SavedRoomState(input.readInt(), input.readBoolean(), input.readBoolean())
                    .also { require(it.roomId in roomIds) }
            }
            require(input.available() == 0) { "Unexpected trailing data in run save" }
            require(currentRoomId in roomIds)
            validateLayout(GeneratedFloorLayout(seed, rooms, edges))
            require(states.map { it.roomId }.toSet().size == states.size)
            RunSaveResult.Success(
                NativeRunSave(
                    seed, stageId, characterId, currentRoomId, health, maxHealth, coins, keys,
                    bombs, items, GeneratedFloorLayout(seed, rooms, edges), states
                )
            )
        }
    } catch (error: Exception) {
        RunSaveResult.Failure(error.message ?: "Invalid run save")
    }
}

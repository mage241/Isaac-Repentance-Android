package com.mage241.isaacandroid

import android.content.Context
import java.io.File

/** Persists the versioned NativeRunSave bytes atomically in app-private storage. */
class RunSaveFileRepository(context: Context) {
    private val directory = File(context.applicationContext.filesDir, "runs")
    private val saveFile = File(directory, "continue.isav")
    private val pendingFile = File(directory, "continue.isav.tmp")

    @Synchronized
    fun save(run: NativeRunSave) {
        val encoded = RunSaveStore.encode(run)
        check(directory.exists() || directory.mkdirs()) { "Cannot create run-save directory" }
        pendingFile.outputStream().buffered().use { stream ->
            stream.write(encoded)
            stream.flush()
        }
        if (saveFile.exists() && !saveFile.delete()) {
            pendingFile.delete()
            throw IllegalStateException("Cannot replace previous run save")
        }
        if (!pendingFile.renameTo(saveFile)) {
            pendingFile.delete()
            throw IllegalStateException("Cannot finalize run save")
        }
    }

    @Synchronized
    fun load(roomLibrary: List<StbRoomTemplate>): RunSaveResult {
        if (!saveFile.isFile) return RunSaveResult.Failure("No saved run")
        return runCatching { RunSaveStore.decode(saveFile.readBytes(), roomLibrary) }
            .getOrElse { RunSaveResult.Failure(it.message ?: "Could not read saved run") }
    }

    @Synchronized
    fun hasSave(): Boolean = saveFile.isFile && saveFile.length() in 16..(2L * 1024 * 1024)

    @Synchronized
    fun delete() {
        pendingFile.delete()
        saveFile.delete()
    }
}

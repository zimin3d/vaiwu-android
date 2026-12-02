package su.neit.vaiwu

import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.Executors

/** Parsed persisted pet save payload with its capture timestamp. */
internal data class LoadedPetSave(
    val coreSave: String,
    val savedAt: Long,
)

/**
 * Serialized atomic persistence store for `pet.save`, running disk writes and
 * deletes on a single-threaded dispatcher so saves never interleave.
 */
internal class PetSaveStore(file: File) {
    private val atomicFile = AtomicFile(file)
    private val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    @Volatile
    var lastSaveAt: Long = 0L
        private set

    fun enqueueSave(coreSave: String, onFailure: () -> Unit) {
        val now = System.currentTimeMillis()
        lastSaveAt = now
        val payload = "$SaveHeader $now\n$coreSave"
        scope.launch {
            if (!writeSave(payload)) {
                withContext(Dispatchers.Main) { onFailure() }
            }
        }
    }

    fun deleteAsync() {
        lastSaveAt = 0L
        scope.launch { atomicFile.delete() }
    }

    /**
     * Reads `pet.save`, returning `null` if no save exists, or throwing on I/O corruption.
     */
    fun readSavedPet(): LoadedPetSave? {
        val data = try {
            atomicFile.openRead().bufferedReader().use { it.readText() }
        } catch (_: FileNotFoundException) {
            return null
        }
        val separator = data.indexOf('\n')
        val header = if (separator >= 0) data.substring(0, separator) else ""
        val savedAt = if (header.startsWith(SaveHeader)) {
            header.removePrefix(SaveHeader).trim().toLongOrNull() ?: System.currentTimeMillis()
        } else {
            System.currentTimeMillis()
        }
        val coreSave = if (separator >= 0) data.substring(separator + 1) else data
        return LoadedPetSave(coreSave = coreSave, savedAt = savedAt)
    }

    fun close() {
        dispatcher.close()
    }

    private fun writeSave(data: String): Boolean {
        val output = try {
            atomicFile.startWrite()
        } catch (_: Exception) {
            return false
        }
        return try {
            output.write(data.toByteArray(Charsets.UTF_8))
            output.fd.sync()
            atomicFile.finishWrite(output)
            true
        } catch (_: Exception) {
            atomicFile.failWrite(output)
            false
        }
    }

    private companion object {
        const val SaveHeader = "VAIWU-ANDROID-1"
    }
}

package com.readinghisword.app.userdata.sync

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The reader's sync folder (docs/kit/05, "Sync through the reader's own storage"), as the sync needs it: list the
 * files, read one, and write this device's own file. [SafSyncFolder] is the real one (any document provider the
 * reader picked: Google Drive, Dropbox, Nextcloud, a Syncthing folder, an SD card); [FileSyncFolder] is a plain
 * directory, for tests.
 *
 * Errors are [IOException]s (the provider or network failed: try again later) or [SecurityException]s (the app
 * lost its access to the folder: the reader has to choose it again).
 */
interface SyncFolder {
    /** The display names of the files in the folder (not sub-folders). */
    fun list(): List<String>

    /** The whole text of [name], or null if there is no such file. */
    fun read(name: String): String?

    /**
     * Replaces (or creates) [name] with [text] so that the folder never holds a half-written [name]: either the old
     * file stays as it was or the new one is complete. Only ever called for this device's own file.
     */
    fun writeAtomically(name: String, text: String)

    /** Removes [name] if it is there (stale copies of this device's own file only). */
    fun delete(name: String)
}

/** A plain directory: the test double, and the reference for what [SafSyncFolder] must do. */
class FileSyncFolder(
    val dir: File,
    /** Tests wrap the stream to fail half-way. */
    private val wrap: (OutputStream) -> OutputStream = { it },
) : SyncFolder {
    override fun list(): List<String> {
        if (!dir.isDirectory) throw IOException("No folder at $dir")
        return dir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: throw IOException("Can't list $dir")
    }

    override fun read(name: String): String? = File(dir, name).takeIf { it.isFile }?.readText()

    override fun writeAtomically(name: String, text: String) {
        val target = File(dir, name)
        val tmp = File(dir, SyncEngine.tempName(name))
        try {
            wrap(tmp.outputStream()).use { it.write(text.toByteArray()) }
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            tmp.delete()
        }
    }

    override fun delete(name: String) {
        File(dir, name).delete()
    }
}

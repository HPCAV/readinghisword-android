package com.readinghisword.core.content

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Packs that came with the app (APK assets `content/<pack>/`). Installed copies win over these; the
 * installer reuses their files by hash so an update of a bundled pack downloads only what changed.
 */
interface BundledSource {
    fun packIds(): List<String>
    fun packList(id: String): PackList?
    fun open(id: String, path: String): InputStream?
}

object NoBundledSource : BundledSource {
    override fun packIds() = emptyList<String>()
    override fun packList(id: String): PackList? = null
    override fun open(id: String, path: String): InputStream? = null
}

/** Bundled packs in a plain folder (`<root>/<pack>/pack.json` + files); used by tests and tools. */
class DirBundledSource(private val root: File) : BundledSource {
    override fun packIds() = root.listFiles()?.filter { File(it, PackStore.PACK_JSON).isFile }?.map { it.name }?.sorted() ?: emptyList()
    override fun packList(id: String) = File(root, "$id/${PackStore.PACK_JSON}").takeIf { it.isFile }?.let { PackJson.parsePackList(it.readText()) }
    override fun open(id: String, path: String) = File(root, "$id/$path").takeIf { it.isFile }?.inputStream()
}

/**
 * Tells readers (ContentRepository) that a pack's files changed, so they drop their caches. Process-wide:
 * the worker and the UI each make their own [PackStore], but they share this.
 */
object ContentEvents {
    private val _generation = MutableStateFlow(0L)

    /** Bumped every time any pack is installed, updated or removed. */
    val generation: StateFlow<Long> = _generation.asStateFlow()

    fun packChanged(@Suppress("UNUSED_PARAMETER") id: String) {
        _generation.value = _generation.value + 1
    }
}

/**
 * The content store on disk (docs/kit/02-ARCHITECTURE.md, "Offline model"):
 *
 * ```
 * <root>/<pack>/            installed pack; visible only once its pack.json is there
 * <root>/.staging/<pack>/   downloads in progress (*.part are partial files, resumed with Range)
 * <root>/.old/<pack>/       the previous copy during the swap; deleted right after
 * <root>/.state/            cached manifest and its ETag
 * ```
 *
 * The swap is two renames (`<pack>` → `.old/<pack>`, `.staging/<pack>` → `<pack>`). [recover] finishes or
 * rolls back a swap that a kill interrupted, so every operation converges when it is simply run again.
 */
fun sha256Hex(input: InputStream): String {
    val md = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(64 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        md.update(buf, 0, n)
    }
    return md.digest().toHex()
}

fun sha256Hex(file: File): String = file.inputStream().use { sha256Hex(it) }

internal fun ByteArray.toHex(): String {
    val sb = StringBuilder(size * 2)
    for (b in this) {
        val v = b.toInt() and 0xff
        sb.append(HEX[v ushr 4]).append(HEX[v and 0xf])
    }
    return sb.toString()
}

private const val HEX = "0123456789abcdef"

class PackStore(val root: File, val bundled: BundledSource = NoBundledSource) {
    companion object {
        const val PACK_JSON = "pack.json"
        private val locks = ConcurrentHashMap<String, ReentrantLock>()
    }

    val stagingRoot = File(root, ".staging")
    val oldRoot = File(root, ".old")
    val stateDir = File(root, ".state")

    fun packDir(id: String) = File(root, PackJson.checkId(id))
    fun stagingDir(id: String) = File(stagingRoot, PackJson.checkId(id))
    private fun oldDir(id: String) = File(oldRoot, PackJson.checkId(id))

    /** One operation per pack at a time, across the worker, the UI and imports in this process. */
    fun <T> withPackLock(id: String, block: () -> T): T = locks.getOrPut(id) { ReentrantLock() }.withLock(block)

    /** The installed (downloaded or imported) copy's file list, or null if only the bundled copy, or none, exists. */
    fun installed(id: String): PackList? {
        val f = File(packDir(id), PACK_JSON)
        if (!f.isFile) return null
        return try {
            PackJson.parsePackList(f.readText())
        } catch (_: InvalidPackException) {
            null
        }
    }

    /** What the reader sees: the installed copy if there is one, else the bundled copy. */
    fun current(id: String): PackList? = installed(id) ?: bundled.packList(id)

    fun installedIds(): List<String> = root.listFiles()
        ?.filter { !it.name.startsWith(".") && File(it, PACK_JSON).isFile }
        ?.map { it.name }?.sorted() ?: emptyList()

    /** Every pack the reader has: installed ones plus bundled ones. */
    fun availableIds(): List<String> = (installedIds() + bundled.packIds()).distinct().sorted()

    /** Bytes the installed copy takes on disk (0 for bundled-only packs). */
    fun installedBytes(id: String): Long = packDir(id).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Bytes used by the whole content store, including partial downloads. */
    fun usedBytes(): Long = if (root.exists()) root.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L

    fun freeBytes(): Long = (if (root.exists()) root else root.parentFile ?: root).usableSpace

    /** Finishes or rolls back a swap interrupted by a kill; safe to call any time. Caller holds the pack lock. */
    fun recover(id: String) {
        val cur = packDir(id)
        val old = oldDir(id)
        val staging = stagingDir(id)
        if (old.exists()) {
            if (!cur.exists()) {
                val target = if (File(staging, PACK_JSON).isFile) staging else old
                if (!target.renameTo(cur)) throw IOException("Can't restore $id")
            }
            old.deleteRecursively()
        }
        // A folder without pack.json is never a pack (e.g. a remove that was cut short).
        if (cur.exists() && !File(cur, PACK_JSON).isFile) cur.deleteRecursively()
    }

    /** Recovers every pack; call once at startup. */
    fun recoverAll() {
        File(root, ".import").deleteRecursively()
        val ids = (oldRoot.listFiles()?.map { it.name } ?: emptyList()) +
            (root.listFiles()?.filter { !it.name.startsWith(".") }?.map { it.name } ?: emptyList())
        ids.distinct().forEach { id ->
            try {
                withPackLock(id) { recover(id) }
            } catch (_: InvalidPackException) {
                File(root, id).takeIf { !id.startsWith(".") }?.deleteRecursively()
            }
        }
    }

    /**
     * Makes a complete staging folder (pack.json written last) the installed pack. Caller holds the pack lock.
     * Between the two renames the pack is briefly absent (readers fall back to the bundled copy), never partial.
     */
    fun swapIn(id: String) {
        val staging = stagingDir(id)
        check(File(staging, PACK_JSON).isFile) { "Staging for $id is not complete" }
        val cur = packDir(id)
        val old = oldDir(id)
        old.deleteRecursively()
        oldRoot.mkdirs()
        if (cur.exists() && !cur.renameTo(old)) throw IOException("Can't move old $id aside")
        if (!staging.renameTo(cur)) {
            if (old.exists()) old.renameTo(cur)
            throw IOException("Can't move $id into place")
        }
        old.deleteRecursively()
        ContentEvents.packChanged(id)
    }

    /** Removes the installed copy (the bundled copy, if any, shows again) and any partial download. */
    fun remove(id: String) = withPackLock(id) {
        recover(id)
        val cur = packDir(id)
        val old = oldDir(id)
        if (cur.exists()) {
            oldRoot.mkdirs()
            old.deleteRecursively()
            if (!cur.renameTo(old)) throw IOException("Can't remove $id")
            old.deleteRecursively()
        }
        stagingDir(id).deleteRecursively()
        ContentEvents.packChanged(id)
    }

    /** Opens a file of the current copy of a pack (installed, else bundled). */
    fun open(id: String, path: String): InputStream? {
        val inst = installed(id)
        if (inst != null) return File(packDir(id), path).takeIf { it.isFile }?.inputStream()
        return bundled.open(id, path)
    }
}

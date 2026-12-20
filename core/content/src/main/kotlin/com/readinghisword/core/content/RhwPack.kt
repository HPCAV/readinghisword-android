package com.readinghisword.core.content

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * `.rhwpack` files for offline transfer, in the layout of the feed's bundles (readinghisword.com docs/app-feed.md,
 * "`.rhwpack` (offline transfer) and bundles"): a zip holding
 *
 * ```
 * rhwpack.json        {"format": 1, "app": "readinghisword", "created": ISO, "packs": [<manifest entry>, …]}
 * packs/<id>.json     each pack's list, exactly as served
 * <id>/<p>            every file of the pack, at its list path
 * ```
 *
 * so a bundle downloaded from the feed imports as it is. Import verifies every file against `packs/<id>.json`
 * before the pack becomes visible; the file may be older than the live manifest.
 * [entryFor] gives the manifest entry to write for a pack (the cached feed's, when known).
 */
class RhwPack(private val store: PackStore, private val entryFor: (String) -> ManifestPack? = { null }) {

    data class ImportResult(val installed: List<String>, val unchanged: List<String>)

    /** Writes the current copy (installed, else bundled) of each pack to [out]. */
    fun export(ids: List<String>, out: OutputStream) {
        val lists = ids.distinct().map { id ->
            store.withPackLock(id) { store.current(id) } ?: throw InvalidPackException("Pack $id is not on this device")
        }
        ZipOutputStream(out).use { zip ->
            val entries = lists.map { list ->
                val e = entryFor(list.id)
                e?.copy(version = list.version, bytes = list.bytes, files = list.files.size, base = list.base ?: e.base)
                    ?: ManifestPack(
                        id = list.id, kind = "", lang = null, title = list.id, version = list.version, bytes = list.bytes,
                        files = list.files.size, list = "packs/${list.id}.json", bundle = null, bundleBytes = null,
                        requires = emptyList(), license = null, retired = false, base = list.base,
                    )
            }
            zip.putNextEntry(ZipEntry(INFO))
            zip.write(PackJson.writeRhwPackInfo(entries, java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.ROOT).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())).toByteArray())
            zip.closeEntry()
            for (list in lists) {
                zip.putNextEntry(ZipEntry("$LISTS${list.id}.json"))
                zip.write(PackJson.writePackList(list).toByteArray())
                zip.closeEntry()
            }
            for (list in lists) {
                for (f in list.files) {
                    val input = store.open(list.id, f.p) ?: throw IOException("Missing ${f.p} in ${list.id}")
                    zip.putNextEntry(ZipEntry("${list.id}/${f.p}"))
                    input.use { it.copyTo(zip, 64 * 1024) }
                    zip.closeEntry()
                }
            }
        }
    }

    /**
     * Reads a `.rhwpack` (or a bundle from the feed) and installs every pack in it whose files all verify. A pack
     * already installed at the same version is left alone. Throws [HashMismatchException] / [InvalidPackException]
     * if any pack in the file is damaged or incomplete, [UnsupportedManifestException] if the file is from a newer
     * format; nothing from a damaged pack becomes visible.
     */
    fun import(input: InputStream): ImportResult {
        val work = File(store.root, ".import/" + UUID.randomUUID().toString())
        try {
            val filesDir = File(work, "files")
            val listsDir = File(work, "lists")
            filesDir.mkdirs()
            listsDir.mkdirs()
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name
                    val dest = when {
                        name == INFO -> {
                            PackJson.parseRhwPackInfo(zip.readBytes().decodeToString())
                            continue
                        }
                        name.startsWith(LISTS) && name.endsWith(".json") && name.indexOf('/', LISTS.length) < 0 ->
                            File(listsDir, PackJson.checkId(name.removePrefix(LISTS).removeSuffix(".json")) + ".json")
                        else -> {
                            val id = PackJson.checkId(name.substringBefore('/', ""))
                            if (id == LISTS.trimEnd('/')) throw InvalidPackException("Unexpected entry $name")
                            File(File(filesDir, id), PackJson.checkPath(name.substringAfter('/', "")))
                        }
                    }
                    dest.parentFile?.mkdirs()
                    FileOutputStream(dest).use { zip.copyTo(it, 64 * 1024) }
                }
            }
            val listFiles = listsDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
            if (listFiles.isEmpty()) throw InvalidPackException("No packs in this file")
            val strays = (filesDir.listFiles()?.map { it.name } ?: emptyList()) - listFiles.map { it.name.removeSuffix(".json") }.toSet()
            if (strays.isNotEmpty()) throw InvalidPackException("Files without a pack list: ${strays.joinToString()}")
            val lists = listFiles.map { lf ->
                val list = PackJson.parsePackList(lf.readText())
                if (list.id != lf.name.removeSuffix(".json")) throw InvalidPackException("${lf.name} names ${list.id}")
                val dir = File(filesDir, list.id)
                for (f in list.files) {
                    val file = File(dir, f.p)
                    if (!file.isFile) throw InvalidPackException("${list.id}: missing ${f.p}")
                    val h = if (file.length() == f.b) sha256Hex(file) else "size ${file.length()}"
                    if (h != f.h) throw HashMismatchException(f.p, f.h, h)
                }
                dir.mkdirs()
                dir to list
            }
            val installed = mutableListOf<String>()
            val unchanged = mutableListOf<String>()
            for ((dir, list) in lists) {
                store.withPackLock(list.id) {
                    store.recover(list.id)
                    if (store.installed(list.id)?.version == list.version) {
                        unchanged += list.id
                        return@withPackLock
                    }
                    // Drop files not in the list, then make the verified folder the staging folder and swap it in.
                    val keep = list.files.map { File(dir, it.p).path }.toSet()
                    dir.walkBottomUp().forEach { f ->
                        if (f != dir && (f.isFile && f.path !in keep || f.isDirectory && f.list().isNullOrEmpty())) f.delete()
                    }
                    writeAtomically(File(dir, PackStore.PACK_JSON), PackJson.writePackList(list))
                    val staging = store.stagingDir(list.id)
                    staging.deleteRecursively()
                    store.stagingRoot.mkdirs()
                    if (!dir.renameTo(staging)) throw IOException("Can't stage ${list.id}")
                    store.swapIn(list.id)
                    installed += list.id
                }
            }
            return ImportResult(installed, unchanged)
        } finally {
            work.deleteRecursively()
            File(store.root, ".import").delete()
        }
    }

    companion object {
        /** The file list of what's inside, at the top of the zip. */
        const val INFO = "rhwpack.json"

        /** Folder of the packs' lists (`packs/<id>.json`). */
        const val LISTS = "packs/"
    }
}

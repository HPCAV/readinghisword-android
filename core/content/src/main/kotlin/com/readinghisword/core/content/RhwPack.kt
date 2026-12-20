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
 * `.rhwpack` files for offline transfer (docs/kit/04-CONTENT-FEED.md, "sneakernet"): a zip holding,
 * for each pack, `<pack>/pack.json` (the file list with hashes) and `<pack>/<path>` for every file.
 * Import verifies every file against the list inside the zip before the pack becomes visible.
 */
class RhwPack(private val store: PackStore) {

    data class ImportResult(val installed: List<String>, val unchanged: List<String>)

    /** Writes the current copy (installed, else bundled) of each pack to [out]. */
    fun export(ids: List<String>, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            for (id in ids.distinct()) {
                val list = store.withPackLock(id) { store.current(id) } ?: throw InvalidPackException("Pack $id is not on this device")
                zip.putNextEntry(ZipEntry("$id/${PackStore.PACK_JSON}"))
                zip.write(PackJson.writePackList(list).toByteArray())
                zip.closeEntry()
                for (f in list.files) {
                    val input = store.open(id, f.p) ?: throw IOException("Missing ${f.p} in $id")
                    zip.putNextEntry(ZipEntry("$id/${f.p}"))
                    input.use { it.copyTo(zip, 64 * 1024) }
                    zip.closeEntry()
                }
            }
        }
    }

    /**
     * Reads a `.rhwpack` and installs every pack in it whose files all verify. A pack already installed
     * at the same version is left alone. Throws [HashMismatchException] / [InvalidPackException] if any
     * pack in the file is damaged or incomplete; nothing from a damaged pack becomes visible.
     */
    fun import(input: InputStream): ImportResult {
        val work = File(store.root, ".import/" + UUID.randomUUID().toString())
        try {
            work.mkdirs()
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name
                    val id = name.substringBefore('/', "")
                    val rel = name.substringAfter('/', "")
                    PackJson.checkId(id)
                    if (rel != PackStore.PACK_JSON) PackJson.checkPath(rel)
                    val dest = File(File(work, id), rel)
                    dest.parentFile?.mkdirs()
                    FileOutputStream(dest).use { zip.copyTo(it, 64 * 1024) }
                }
            }
            val packs = work.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name } ?: emptyList()
            if (packs.isEmpty()) throw InvalidPackException("No packs in this file")
            val lists = packs.map { dir ->
                val lf = File(dir, PackStore.PACK_JSON)
                if (!lf.isFile) throw InvalidPackException("${dir.name}: no pack.json")
                val list = PackJson.parsePackList(lf.readText())
                if (list.id != dir.name) throw InvalidPackException("${dir.name}: pack.json names ${list.id}")
                for (f in list.files) {
                    val file = File(dir, f.p)
                    if (!file.isFile) throw InvalidPackException("${list.id}: missing ${f.p}")
                    val h = if (file.length() == f.b) sha256Hex(file) else "size ${file.length()}"
                    if (h != f.h) throw HashMismatchException(f.p, f.h, h)
                }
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
                    val keep = list.files.map { File(dir, it.p).path }.toSet() + File(dir, PackStore.PACK_JSON).path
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
}

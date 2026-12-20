package com.readinghisword.core.content

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** What an install did; `downloaded` counts files fetched over the network (the rest were reused). */
data class InstallResult(val id: String, val version: String, val downloaded: Int, val reused: Int, val alreadyInstalled: Boolean)

/** Progress callback: bytes ready (reused or downloaded) out of the pack's total. */
typealias InstallProgress = suspend (done: Long, total: Long) -> Unit

/**
 * Installs or updates one pack (docs/kit/02-ARCHITECTURE.md, "Offline model"):
 *
 * 1. Every file of the target list is put into `.staging/<pack>/`: kept if already staged and correct,
 *    else copied from the installed or bundled copy when one has the same SHA-256 (update = diff by hash),
 *    else downloaded into `<file>.part`, resuming with `Range` if a partial file is there.
 * 2. Each file's SHA-256 is checked before it counts as staged; a mismatch throws [HashMismatchException].
 * 3. Anything else in staging is deleted, `pack.json` is written last, and [PackStore.swapIn] moves the
 *    folder into place. Killed at any point, running it again picks up where it stopped.
 */
class PackInstaller(private val store: PackStore, private val http: OkHttpClient) {

    suspend fun install(target: PackList, fileUrl: (PackFile) -> HttpUrl, progress: InstallProgress = { _, _ -> }): InstallResult =
        withContext(Dispatchers.IO) {
            val id = PackJson.checkId(target.id)
            target.files.forEach { PackJson.checkPath(it.p) }
            store.withPackLock(id) {
                store.recover(id)
            }
            // Pack lock is a plain lock; hold it only around the short, non-suspending steps. Two installs of
            // one pack can't run at once anyway: WorkManager work is unique per pack.
            val installed = store.installed(id)
            if (installed != null && installed.version == target.version && sameFiles(installed, target)) {
                return@withContext InstallResult(id, target.version, 0, 0, alreadyInstalled = true)
            }
            val staging = store.stagingDir(id)
            staging.mkdirs()
            File(staging, PackStore.PACK_JSON).delete()

            val sources = reuseSources(id, installed)
            val total = target.bytes
            var done = 0L
            var downloaded = 0
            var reused = 0
            progress(0, total)
            for (f in target.files) {
                currentCoroutineContext().ensureActive()
                val dest = File(staging, f.p)
                if (dest.isFile && dest.length() == f.b && sha256Hex(dest) == f.h) {
                    done += f.b
                    progress(done, total)
                    continue
                }
                dest.delete()
                dest.parentFile?.mkdirs()
                if (copyFromLocal(f, dest, sources)) {
                    reused++
                } else {
                    download(f, fileUrl(f), dest) { n -> progress(done + n, total) }
                    downloaded++
                }
                done += f.b
                progress(done, total)
            }
            store.withPackLock(id) {
                pruneStaging(staging, target)
                writeAtomically(File(staging, PackStore.PACK_JSON), PackJson.writePackList(target))
                store.recover(id)
                store.swapIn(id)
            }
            InstallResult(id, target.version, downloaded, reused, alreadyInstalled = false)
        }

    private fun sameFiles(a: PackList, b: PackList) = a.files.map { it.p to it.h }.toSet() == b.files.map { it.p to it.h }.toSet()

    /** hash → a way to open a local file with that hash (installed copy first, then bundled). */
    private fun reuseSources(id: String, installed: PackList?): Map<String, () -> InputStream?> {
        val m = HashMap<String, () -> InputStream?>()
        store.bundled.packList(id)?.files?.forEach { f -> m[f.h] = { store.bundled.open(id, f.p) } }
        installed?.files?.forEach { f -> m[f.h] = { File(store.packDir(id), f.p).takeIf { it.isFile }?.inputStream() } }
        return m
    }

    /** Copies a local file with the same hash into place, verifying it on the way. False if none or it didn't match. */
    private fun copyFromLocal(f: PackFile, dest: File, sources: Map<String, () -> InputStream?>): Boolean {
        val open = sources[f.h] ?: return false
        val tmp = File(dest.parentFile, dest.name + ".copy")
        try {
            val input = open() ?: return false
            val md = MessageDigest.getInstance("SHA-256")
            var n = 0L
            input.use { inp ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val r = inp.read(buf)
                        if (r < 0) break
                        md.update(buf, 0, r)
                        out.write(buf, 0, r)
                        n += r
                    }
                    out.fd.sync()
                }
            }
            if (n != f.b || md.digest().toHex() != f.h) {
                tmp.delete()
                return false
            }
            if (!tmp.renameTo(dest)) throw IOException("Can't stage ${f.p}")
            return true
        } catch (e: IOException) {
            tmp.delete()
            if (isNoSpace(e)) throw e
            return false
        }
    }

    /** Downloads one file into `<dest>.part` (resuming), verifies it, then renames it to `dest`. */
    private suspend fun download(f: PackFile, url: HttpUrl, dest: File, onBytes: suspend (Long) -> Unit) {
        val part = File(dest.parentFile, dest.name + ".part")
        if (part.length() > f.b) part.delete()
        if (f.b == 0L) part.writeBytes(ByteArray(0))
        var restarts = 0
        while (part.length() < f.b) {
            currentCoroutineContext().ensureActive()
            val have = part.length()
            val req = Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
            http.newCall(req).execute().use { resp ->
                val append = when {
                    resp.code == 206 && have > 0 && contentRangeStart(resp.header("Content-Range")) == have -> true
                    resp.code == 200 -> false
                    resp.code == 416 || resp.code == 206 -> {
                        // The server can't serve the rest we asked for: start this file over.
                        part.delete()
                        if (++restarts > 2) throw IOException("Range not honored for ${f.p}")
                        null
                    }
                    else -> throw IOException("${f.p}: HTTP ${resp.code}")
                }
                if (append != null) {
                    var written = if (append) have else 0L
                    FileOutputStream(part, append).use { out ->
                        resp.body.byteStream().use { inp ->
                            val buf = ByteArray(64 * 1024)
                            var lastReport = 0L
                            while (written <= f.b) {
                                currentCoroutineContext().ensureActive()
                                val r = inp.read(buf)
                                if (r < 0) break
                                out.write(buf, 0, r)
                                written += r
                                if (written - lastReport >= 256 * 1024) {
                                    lastReport = written
                                    onBytes(written)
                                }
                            }
                        }
                        out.fd.sync()
                    }
                    if (written < f.b) throw IOException("Connection ended early for ${f.p} ($written of ${f.b})")
                }
            }
        }
        val actual = if (part.length() == f.b) sha256Hex(part) else "size ${part.length()} != ${f.b}"
        if (actual != f.h) {
            part.delete()
            throw HashMismatchException(f.p, f.h, actual)
        }
        if (!part.renameTo(dest)) throw IOException("Can't stage ${f.p}")
    }

    private fun contentRangeStart(v: String?): Long? =
        v?.removePrefix("bytes")?.trim()?.substringBefore('-')?.trim()?.toLongOrNull()

    /** Deletes everything in staging that isn't a file of the target list (old files, .part, .copy, stray dirs). */
    private fun pruneStaging(staging: File, target: PackList) {
        val keep = target.files.map { File(staging, it.p).path }.toSet()
        staging.walkBottomUp().forEach { f ->
            if (f == staging) return@forEach
            if (f.isFile && f.path !in keep) f.delete()
            if (f.isDirectory && f.list().isNullOrEmpty()) f.delete()
        }
        target.files.forEach { f ->
            val d = File(staging, f.p)
            if (!d.isFile || d.length() != f.b) throw IOException("Staging lost ${f.p}")
        }
    }
}

/** True for "no space left on device" (ENOSPC), which retrying won't fix. */
fun isNoSpace(e: Throwable): Boolean {
    var t: Throwable? = e
    while (t != null) {
        val m = t.message ?: ""
        if (m.contains("ENOSPC") || m.contains("No space left", ignoreCase = true)) return true
        t = t.cause
    }
    return false
}

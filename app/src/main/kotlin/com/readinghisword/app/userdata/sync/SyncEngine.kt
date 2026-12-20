package com.readinghisword.app.userdata.sync

import com.readinghisword.app.userdata.ExportCrypto
import com.readinghisword.app.userdata.ExportFormat
import com.readinghisword.app.userdata.ReaderData
import com.readinghisword.app.userdata.UserDataMerge
import com.readinghisword.app.userdata.UserDataStore
import com.readinghisword.app.userdata.Versioned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant

/**
 * One sync (docs/kit/05): read every `rhw-sync-*.json` in the folder, merge them into the reader's data
 * ([UserDataMerge], the same rule as import), then write this device's own file, `rhw-sync-<deviceId>.json`
 * (export format 2, in the passphrase envelope when the reader set a sync passphrase). Other devices' files are
 * only ever read.
 *
 * Failure leaves things whole: nothing reaches the database until every file has been read and merged in memory,
 * and the own file is replaced atomically ([SyncFolder.writeAtomically]). A file that can't be opened (damaged,
 * another passphrase) is skipped and reported; the others still sync.
 */
class SyncEngine(
    private val store: UserDataStore,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * Files already decoded, by name: (SHA-256 of the text, its data). Keeps a protected file that hasn't changed
     * from going through the passphrase's key derivation (slow on purpose) on every sync. Pass the same map each time.
     */
    private val decoded: MutableMap<String, Pair<String, ReaderData>> = HashMap(),
) {

    enum class Problem {
        /** The app lost its access to the folder (or it is gone): choose it again. */
        NO_ACCESS,
        /** The folder couldn't be read or written just now (offline, provider error): try again later. */
        UNREACHABLE,
        /** Some files are protected and this device has no sync passphrase. */
        NEED_PASSPHRASE,
        /** Some files are protected with another passphrase. */
        WRONG_PASSPHRASE,
        /** Some file isn't a sync file the app can read. */
        DAMAGED,
    }

    data class Result(
        /** True when the folder now holds this device's data (the own file was written, or already up to date). */
        val ok: Boolean,
        val summary: UserDataMerge.Summary = UserDataMerge.Summary(),
        val problems: Set<Problem> = emptySet(),
        val filesRead: Int = 0,
        val wrote: Boolean = false,
        /** Fingerprint of what the own file holds; pass it back as `lastWritten` to skip rewriting the same data. */
        val written: String? = null,
        /** The reader's data after this sync (what the own file carries). */
        val data: ReaderData? = null,
    )

    val ownName: String get() = fileName(store.deviceId)

    /**
     * Runs one sync. [lastWritten] is the [Result.written] of the last sync that wrote the own file: when the data
     * and passphrase are the same and the file is still there, it isn't written again (no needless uploads).
     */
    suspend fun sync(folder: SyncFolder, passphrase: String?, lastWritten: String? = null): Result = withContext(Dispatchers.IO) {
        val names = try {
            folder.list()
        } catch (_: SecurityException) {
            return@withContext Result(false, problems = setOf(Problem.NO_ACCESS))
        } catch (_: IOException) {
            return@withContext Result(false, problems = setOf(Problem.UNREACHABLE))
        }
        val problems = mutableSetOf<Problem>()
        val files = ArrayList<ReaderData>()
        var allRead = true
        for (name in names.filter(::isSyncFile)) {
            val text = try {
                folder.read(name) ?: continue
            } catch (_: SecurityException) {
                return@withContext Result(false, problems = setOf(Problem.NO_ACCESS))
            } catch (_: IOException) {
                problems += Problem.UNREACHABLE
                allRead = false
                continue
            }
            try {
                val hash = sha256(text + "\u0000" + passphrase.orEmpty())
                val data = decoded[name]?.takeIf { it.first == hash }?.second
                    ?: decode(text, passphrase).also { decoded[name] = hash to it }
                files += data
            } catch (e: Exception) {
                allRead = false
                // This device's own file under an older passphrase (or cut short): it is about to be rewritten.
                if (name == ownName) continue
                problems += when (e) {
                    is UserDataStore.PassphraseNeeded -> Problem.NEED_PASSPHRASE
                    is ExportCrypto.WrongPassphrase -> Problem.WRONG_PASSPHRASE
                    else -> Problem.DAMAGED
                }
            }
        }
        val incoming = files.fold(ReaderData()) { acc, d -> UserDataMerge.merge(acc, d).data }
        val now = clock()
        val (data, summary) = store.mergeFromSync(incoming) { merged ->
            // Compaction needs every device's file: one we couldn't read may still hold a live copy.
            if (allRead) compactTombstones(merged, files, now) else merged
        }

        val own = ownName
        val fingerprint = fingerprint(data, store.deviceId, passphrase)
        if (fingerprint == lastWritten && own in names) {
            return@withContext Result(true, summary, problems, files.size, wrote = false, written = fingerprint, data = data)
        }
        val plain = ExportFormat.toText(ExportFormat.encode(data, store.deviceId, Instant.ofEpochMilli(now).toString()))
        val text = if (passphrase.isNullOrEmpty()) plain else ExportFormat.toText(ExportCrypto.encrypt(plain, passphrase))
        try {
            folder.writeAtomically(own, text)
        } catch (_: SecurityException) {
            return@withContext Result(false, summary, problems + Problem.NO_ACCESS, files.size, data = data)
        } catch (_: IOException) {
            return@withContext Result(false, summary, problems + Problem.UNREACHABLE, files.size, data = data)
        }
        // A provider that refused a name already taken may have left "rhw-sync-<id> (1).json" copies: tidy them.
        names.filter { it != own && isOwnCopy(it, store.deviceId) }.forEach { runCatching { folder.delete(it) } }
        Result(true, summary, problems, files.size, wrote = true, written = fingerprint, data = data)
    }

    private fun decode(text: String, passphrase: String?): ReaderData {
        var o = ExportFormat.parse(text)
        if (ExportCrypto.isEnvelope(o)) {
            if (passphrase.isNullOrEmpty()) throw UserDataStore.PassphraseNeeded()
            o = ExportFormat.parse(ExportCrypto.decrypt(o, passphrase))
        }
        val decoded = ExportFormat.decode(o)
        // A website export dropped into the folder by hand: its plan is the website's single plan, which an
        // import takes only when there is none. Sync files themselves are format 2 and never take this path.
        return if (decoded.legacyPlan) decoded.data.copy(plans = emptyMap()) else decoded.data
    }

    companion object {
        const val PREFIX = "rhw-sync-"
        const val SUFFIX = ".json"
        const val TOMBSTONE_DAYS = UserDataStore.TOMBSTONE_DAYS
        private const val DAY = 86_400_000L

        private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        fun fileName(deviceId: String) = "$PREFIX$deviceId$SUFFIX"
        fun isSyncFile(name: String) = name.startsWith(PREFIX) && name.endsWith(SUFFIX)
        private fun isOwnCopy(name: String, deviceId: String) = isSyncFile(name) && name.startsWith("$PREFIX$deviceId ")

        /** The name a folder uses while it writes [name]; never matches [isSyncFile]. */
        fun tempName(name: String) = "rhw-tmp-" + name.removePrefix(PREFIX).removeSuffix(SUFFIX) + ".part"

        /**
         * Tombstones older than [TOMBSTONE_DAYS] can go once every device's file has seen the delete: each file
         * has the tombstone too, or no copy of the record at all. A file that still holds a live copy keeps the
         * tombstone here, so the record can't come back.
         */
        fun compactTombstones(d: ReaderData, files: List<ReaderData>, now: Long): ReaderData {
            fun <T : Versioned> keep(table: Map<String, T>, of: (ReaderData) -> Map<String, T>): Map<String, T> =
                table.filter { (k, r) ->
                    val old = r.deletedAt?.let { now - it > TOMBSTONE_DAYS * DAY } ?: false
                    !(old && files.all { f -> of(f)[k]?.isDeleted ?: true })
                }
            return d.copy(
                marks = keep(d.marks) { it.marks },
                read = keep(d.read) { it.read },
                plans = keep(d.plans) { it.plans },
                history = keep(d.history) { it.history },
                collections = keep(d.collections) { it.collections },
                settings = keep(d.settings) { it.settings },
            )
        }

        /** What the own file carries, without its save time; the passphrase is in it so a new one rewrites the file. */
        fun fingerprint(d: ReaderData, deviceId: String, passphrase: String?): String {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(ExportFormat.toText(ExportFormat.encode(d, deviceId, "")).toByteArray())
            md.update(0)
            md.update(passphrase.orEmpty().toByteArray())
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

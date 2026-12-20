package com.readinghisword.core.content

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** The manifest format this app understands (docs/kit/04-CONTENT-FEED.md, "Versioning rules"). */
const val MANIFEST_FORMAT = 1

/**
 * One pack as the manifest describes it (`/app/v1/manifest.json`, `packs[]`; readinghisword.com docs/app-feed.md).
 * Besides the kit's fields: [base] (the URL folder of its files), [bundleHash], and for Bibles [bibleId], [short],
 * [defaultFor] (interface languages whose default Bible it is) and [scope] (`nt` for New Testament-only), [book]
 * for study packs, [machineTranslated] for translated outlines, and [retiredAt].
 */
data class ManifestPack(
    val id: String,
    val kind: String,
    val lang: String?,
    val title: String,
    val version: String,
    val bytes: Long,
    val files: Int,
    val list: String,
    val bundle: String?,
    val bundleBytes: Long?,
    val requires: List<String>,
    val license: String?,
    val retired: Boolean,
    val base: String? = null,
    /** `bundled` (in the APK, refreshed from the feed), `auto` (downloaded on first launch when it matches the reader's language) or `optional`. */
    val defaultMode: String = "optional",
    val bundleHash: String? = null,
    val bibleId: String? = null,
    val short: String? = null,
    val defaultFor: List<String> = emptyList(),
    val scope: String? = null,
    val book: String? = null,
    val machineTranslated: Boolean = false,
    val retiredAt: String? = null,
)

data class Manifest(
    val format: Int,
    val generated: String,
    val minAppVersion: Int,
    val packs: List<ManifestPack>,
    val site: String? = null,
) {
    fun pack(id: String): ManifestPack? = packs.firstOrNull { it.id == id }

    /**
     * The packs to download on first launch for a reader of interface language [lang] (docs/app-feed.md, `auto`):
     * the translated outlines `outlines-<outlinesLang>` and the language's default Bible (the Bible pack whose
     * `defaultFor` lists [lang], else the one whose `bibleId` is [defaultBible]). Retired packs never.
     */
    fun languagePacks(lang: String, outlinesLang: String, defaultBible: String? = null): List<ManifestPack> {
        val live = packs.filter { !it.retired }
        val outlines = live.firstOrNull { it.id == "outlines-" + outlinesLang.lowercase() && outlinesLang != "en" }
        val bibles = live.filter { it.kind == "bible" }
        val bible = bibles.firstOrNull { lang in it.defaultFor }
            ?: defaultBible?.let { id -> bibles.firstOrNull { it.bibleId == id } }
        return listOfNotNull(outlines, bible)
    }
}

/** One file of a pack: path inside the pack, size in bytes, SHA-256 (lowercase hex) of the bytes as served. */
data class PackFile(val p: String, val b: Long, val h: String)

/**
 * A pack's file list (`/app/v1/packs/<id>.json`). The same shape is written as `pack.json` in an
 * installed pack's folder and in the bundled assets, so "which version is installed" is one read.
 */
data class PackList(val id: String, val version: String, val base: String?, val files: List<PackFile>) {
    val bytes: Long get() = files.sumOf { it.b }

    /** The version the feed gives this list ([packVersion]); equals [version] for any list the feed serves. */
    fun computedVersion(): String = packVersion(files, base ?: "")
}

/**
 * A pack's version as the feed computes it (make-manifest.php): the first 16 hex digits of the SHA-256 of the
 * lines `p<TAB>b<TAB>h`, sorted by `p` (bytewise, as PHP's strcmp), joined with `\n`, then `\n` and [base].
 */
fun packVersion(files: List<PackFile>, base: String): String {
    val sorted = files.sortedWith { a, b -> compareUtf8(a.p, b.p) }
    val canon = sorted.joinToString("\n") { "${it.p}\t${it.b}\t${it.h}" } + "\n" + base
    return java.security.MessageDigest.getInstance("SHA-256").digest(canon.toByteArray(Charsets.UTF_8)).toHex().substring(0, 16)
}

private fun compareUtf8(a: String, b: String): Int {
    val x = a.toByteArray(Charsets.UTF_8)
    val y = b.toByteArray(Charsets.UTF_8)
    for (i in 0 until minOf(x.size, y.size)) {
        val d = (x[i].toInt() and 0xff) - (y[i].toInt() and 0xff)
        if (d != 0) return d
    }
    return x.size - y.size
}

/** The manifest says `format` is newer than this app understands, or asks for a newer app. */
class UnsupportedManifestException(message: String) : Exception(message)

/** A downloaded, copied or imported file's SHA-256 is not the one its pack list names. */
class HashMismatchException(val path: String, val expected: String, val actual: String) :
    java.io.IOException("SHA-256 mismatch for $path: expected $expected, got $actual")

/** A pack list or manifest that can't be used (bad JSON, unsafe paths, wrong id). */
class InvalidPackException(message: String) : Exception(message)

internal object PackJson {
    val json = Json { ignoreUnknownKeys = true }

    private val ID = Regex("^[a-z0-9][a-z0-9._-]{0,63}$")
    private val HEX64 = Regex("^[0-9a-f]{64}$")

    fun checkId(id: String): String {
        if (!ID.matches(id)) throw InvalidPackException("Bad pack id: $id")
        return id
    }

    /** Pack paths are relative, `/`-separated, without `.`/`..` segments, and never our own `pack.json`. */
    fun checkPath(p: String): String {
        val bad = p.isEmpty() || p.startsWith("/") || p.contains('\\') || p.contains('\u0000') ||
            p == PackStore.PACK_JSON || p.split('/').any { it.isEmpty() || it == "." || it == ".." }
        if (bad) throw InvalidPackException("Unsafe path in pack: $p")
        return p
    }

    fun parseManifest(text: String): Manifest {
        val o = try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            throw InvalidPackException("Manifest is not JSON: ${e.message}")
        }
        val format = o["format"]?.jsonPrimitive?.intOrNull ?: throw InvalidPackException("Manifest has no format")
        if (format > MANIFEST_FORMAT) {
            throw UnsupportedManifestException("Manifest format $format is newer than $MANIFEST_FORMAT; update the app")
        }
        val packs = (o["packs"] as? JsonArray ?: JsonArray(emptyList())).mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            val id = p.str("id") ?: return@mapNotNull null
            if (!ID.matches(id)) return@mapNotNull null
            ManifestPack(
                id = id,
                kind = p.str("kind") ?: "",
                lang = p.str("lang"),
                title = p.str("title") ?: id,
                version = p.str("version") ?: "",
                bytes = p["bytes"]?.jsonPrimitive?.longOrNull ?: 0L,
                files = p["files"]?.jsonPrimitive?.intOrNull ?: 0,
                list = p.str("list") ?: "packs/$id.json",
                bundle = p.str("bundle"),
                bundleBytes = p["bundleBytes"]?.jsonPrimitive?.longOrNull,
                requires = p.strings("requires"),
                license = p.str("license"),
                retired = p.bool("retired"),
                base = p.str("base"),
                defaultMode = p.str("default") ?: "optional",
                bundleHash = p.str("bundleHash")?.lowercase()?.takeIf { HEX64.matches(it) },
                bibleId = p.str("bibleId"),
                short = p.str("short"),
                defaultFor = p.strings("defaultFor"),
                scope = p.str("scope"),
                book = p.str("book"),
                machineTranslated = p.bool("machineTranslated"),
                retiredAt = p.str("retiredAt"),
            )
        }
        return Manifest(format, o.str("generated") ?: "", o["minAppVersion"]?.jsonPrimitive?.intOrNull ?: 0, packs, o.str("site"))
    }

    fun parsePackList(text: String): PackList {
        try {
            val o = json.parseToJsonElement(text).jsonObject
            val id = checkId(o.str("id") ?: throw InvalidPackException("Pack list has no id"))
            val files = o.getValue("files").jsonArray.map {
                val f = it.jsonObject
                val h = f.getValue("h").jsonPrimitive.content.lowercase()
                if (!HEX64.matches(h)) throw InvalidPackException("Bad hash in pack $id")
                val b = f.getValue("b").jsonPrimitive.long
                if (b < 0) throw InvalidPackException("Bad size in pack $id")
                PackFile(checkPath(f.getValue("p").jsonPrimitive.content), b, h)
            }
            if (files.map { it.p }.toSet().size != files.size) throw InvalidPackException("Duplicate path in pack $id")
            return PackList(id, o.str("version") ?: "", o.str("base"), files)
        } catch (e: InvalidPackException) {
            throw e
        } catch (e: Exception) {
            throw InvalidPackException("Bad pack list: ${e.message}")
        }
    }

    fun writePackList(list: PackList): String = buildJsonObject {
        put("id", list.id)
        put("version", list.version)
        list.base?.let { put("base", it) }
        put("files", buildJsonArray {
            list.files.forEach { f ->
                add(buildJsonObject {
                    put("p", f.p)
                    put("b", f.b)
                    put("h", f.h)
                })
            }
        })
    }.toString()

    /**
     * `rhwpack.json` at the top of a `.rhwpack` / bundle: `{"format": 1, "app": "readinghisword", "created", "packs": [<manifest entry>]}`.
     * Returns the manifest entries; a newer format than this app understands throws [UnsupportedManifestException].
     */
    fun parseRhwPackInfo(text: String): List<ManifestPack> {
        val o = try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            throw InvalidPackException("rhwpack.json is not JSON: ${e.message}")
        }
        val format = o["format"]?.jsonPrimitive?.intOrNull ?: throw InvalidPackException("rhwpack.json has no format")
        if (format > MANIFEST_FORMAT) throw UnsupportedManifestException("This file's format $format is newer than $MANIFEST_FORMAT; update the app")
        o.str("app")?.let { if (it != "readinghisword") throw InvalidPackException("Not a Reading His Word pack file ($it)") }
        return parseManifest(buildJsonObject { put("format", format); o["packs"]?.let { put("packs", it) } }.toString()).packs
    }

    /** `rhwpack.json` for packs being exported: their manifest entries (from the feed when known). */
    fun writeRhwPackInfo(entries: List<ManifestPack>, created: String): String = buildJsonObject {
        put("format", MANIFEST_FORMAT)
        put("app", "readinghisword")
        put("created", created)
        put("packs", buildJsonArray { entries.forEach { add(writeEntry(it)) } })
    }.toString()

    private fun writeEntry(p: ManifestPack): JsonObject = buildJsonObject {
        put("id", p.id)
        put("kind", p.kind)
        p.lang?.let { put("lang", it) }
        put("title", p.title)
        put("version", p.version)
        put("bytes", p.bytes)
        put("files", p.files)
        put("list", p.list)
        p.base?.let { put("base", it) }
        put("default", p.defaultMode)
        put("requires", buildJsonArray { p.requires.forEach { add(JsonPrimitive(it)) } })
        p.license?.let { put("license", it) }
        p.bibleId?.let { put("bibleId", it) }
        p.short?.let { put("short", it) }
        if (p.defaultFor.isNotEmpty()) put("defaultFor", buildJsonArray { p.defaultFor.forEach { add(JsonPrimitive(it)) } })
        p.scope?.let { put("scope", it) }
        p.book?.let { put("book", it) }
        if (p.machineTranslated) put("machineTranslated", true)
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.bool(k: String): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull ?: false
    private fun JsonObject.strings(k: String): List<String> =
        (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
}

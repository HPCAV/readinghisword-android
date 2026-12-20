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

/** One pack as the manifest describes it (`/app/v1/manifest.json`, `packs[]`). */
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
)

data class Manifest(
    val format: Int,
    val generated: String,
    val minAppVersion: Int,
    val packs: List<ManifestPack>,
) {
    fun pack(id: String): ManifestPack? = packs.firstOrNull { it.id == id }
}

/** One file of a pack: path inside the pack, size in bytes, SHA-256 (lowercase hex) of the bytes as served. */
data class PackFile(val p: String, val b: Long, val h: String)

/**
 * A pack's file list (`/app/v1/packs/<id>.json`). The same shape is written as `pack.json` in an
 * installed pack's folder and in the bundled assets, so "which version is installed" is one read.
 */
data class PackList(val id: String, val version: String, val base: String?, val files: List<PackFile>) {
    val bytes: Long get() = files.sumOf { it.b }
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
                requires = (p["requires"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
                license = p.str("license"),
                retired = p["retired"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }
        return Manifest(format, o.str("generated") ?: "", o["minAppVersion"]?.jsonPrimitive?.intOrNull ?: 0, packs)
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

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
}

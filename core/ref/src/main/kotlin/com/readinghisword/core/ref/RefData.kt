package com.readinghisword.core.ref

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A Bible book as the parser sees it: `name` in the interface language, `en` the English name. */
data class Book(
    val id: String,
    val slug: String,
    val name: String,
    val chapters: Int,
    val en: String? = null,
)

/** One interface language's book names and its word for a single psalm ("Psalm", "Salmo", …). */
data class LangNames(val code: String, val psalm: String, val names: Map<String, String>)

/**
 * The parser's data, generated from the website's ref.js and i18n.js by tools/export-refdata.mjs.
 * Insertion order of every map and list matters (later spellings never steal earlier ones), so
 * everything is kept in [LinkedHashMap]s exactly in the file's order.
 */
class RefData internal constructor(
    val books: List<Book>,
    internal val aliases: LinkedHashMap<String, List<String>>,
    internal val numbered: List<Pair<List<String>, List<String>>>,
    internal val aliasesEs: LinkedHashMap<String, List<String>>,
    internal val numberedEs: List<List<String>>,
    internal val numWords: Map<String, Int>,
    internal val stems: List<String>,
    internal val cjkSuffix: LinkedHashMap<String, List<List<String>>>,
    internal val packs: List<Pack>,
    val langs: List<LangNames>,
) {
    internal class Pack(
        val code: String,
        val aliases: LinkedHashMap<String, List<String>>,
        val numbered: LinkedHashMap<String, List<String>>,
    )

    /** The books with names in [lang] (English names where a language has none). */
    fun booksFor(lang: String): List<Book> {
        val names = langs.firstOrNull { it.code == lang }?.names.orEmpty()
        return books.map { it.copy(name = names[it.id] ?: it.name, en = it.name) }
    }

    fun psalmFor(lang: String): String =
        langs.firstOrNull { it.code == lang }?.psalm ?: langs.firstOrNull { it.code == "en" }?.psalm ?: "Psalm"

    companion object {
        const val RESOURCE = "/rhw/ref/refdata.json"

        fun fromResource(): RefData {
            val stream = RefData::class.java.getResourceAsStream(RESOURCE)
                ?: error("Missing $RESOURCE")
            return parse(stream.use { it.readBytes().decodeToString() })
        }

        fun parse(json: String): RefData {
            val root = Json.parseToJsonElement(json).jsonObject
            fun strList(e: kotlinx.serialization.json.JsonElement) = e.jsonArray.map { it.jsonPrimitive.content }
            fun strListMap(o: JsonObject?) =
                LinkedHashMap<String, List<String>>().apply { o?.forEach { (k, v) -> put(k, strList(v)) } }

            val books = root.getValue("books").jsonArray.map {
                val b = it.jsonObject
                Book(
                    id = b.getValue("id").jsonPrimitive.content,
                    slug = b.getValue("slug").jsonPrimitive.content,
                    name = b.getValue("name").jsonPrimitive.content,
                    chapters = b.getValue("chapters").jsonPrimitive.int,
                )
            }
            val numbered = root.getValue("numbered").jsonArray.map {
                val g = it.jsonObject
                strList(g.getValue("ids")) to strList(g.getValue("names"))
            }
            val numWords = root.getValue("numWords").jsonObject.mapValues { it.value.jsonPrimitive.int }
            val cjkSuffix = LinkedHashMap<String, List<List<String>>>().apply {
                root.getValue("cjkSuffix").jsonObject.forEach { (k, v) -> put(k, v.jsonArray.map { f -> strList(f) }) }
            }
            val packs = root.getValue("packs").jsonArray.map {
                val p = it.jsonObject
                Pack(
                    code = p.getValue("code").jsonPrimitive.content,
                    aliases = strListMap(p["aliases"] as? JsonObject),
                    numbered = strListMap(p["numbered"] as? JsonObject),
                )
            }
            val langs = root.getValue("langs").jsonArray.map {
                val l = it.jsonObject
                LangNames(
                    code = l.getValue("code").jsonPrimitive.content,
                    psalm = l.getValue("psalm").jsonPrimitive.content,
                    names = l.getValue("names").jsonObject.mapValues { n -> n.value.jsonPrimitive.content },
                )
            }
            return RefData(
                books = books,
                aliases = strListMap(root.getValue("aliases").jsonObject),
                numbered = numbered,
                aliasesEs = strListMap(root.getValue("aliasesEs").jsonObject),
                numberedEs = (root.getValue("numberedEs") as JsonArray).map { strList(it) },
                numWords = numWords,
                stems = strList(root.getValue("stems")),
                cjkSuffix = cjkSuffix,
                packs = packs,
                langs = langs,
            )
        }
    }
}

package com.readinghisword.app.content.study

import com.readinghisword.app.content.BibleBook
import com.readinghisword.app.content.Lesson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Small real files from readinghisword.com/study/data (trimmed), in src/test/resources/passage. */
object Fixtures {
    fun text(name: String): String =
        Fixtures::class.java.getResourceAsStream("/passage/$name")!!.use { it.readBytes().decodeToString() }

    val books: List<BibleBook> by lazy {
        Json.parseToJsonElement(text("meta.json")).jsonObject.getValue("books").jsonArray.map {
            val o = it.jsonObject
            BibleBook(
                o.getValue("id").jsonPrimitive.content, o.getValue("slug").jsonPrimitive.content, o.getValue("name").jsonPrimitive.content,
                o.getValue("chapters").jsonPrimitive.int, o.getValue("t").jsonPrimitive.content,
            )
        }
    }

    /** The lesson of 2024-10-06 on Jude 1 (outline-jude-1.html). */
    val judeLesson = Lesson(
        id = "1UxyM6JSXOLBzaHTzXIdE5lbt-KGmkcfHosEZ0urXJQY",
        path = "/lessons/2024-10-06-jude-1/",
        passage = "Jude 1",
        heading = "Infiltrators in the Church",
        seriesTitle = "General Epistles",
        seriesSlug = "general-epistles",
        date = "2024-10-06",
    )
}

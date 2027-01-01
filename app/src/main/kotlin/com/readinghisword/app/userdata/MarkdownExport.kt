package com.readinghisword.app.userdata

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The human-readable notes export (readinghisword-notes-<date>.md): Bible marks grouped by book in Bible order,
 * then lesson marks grouped by lesson, each under a heading with its reference, the quoted text, highlight
 * color, bookmark and date, then the note. Quotes are what the mark already holds (outline snippets and free
 * Bible versions only; the app never stores licensed text). [renderForSharing] is the same layout for the items
 * the reader picked to send to another app. Pure, for tests.
 */
object MarkdownExport {
    /**
     * [bookOrder] gives a book slug's position in the Bible (unknown books go last, by slug); [bookName] its
     * display name (else the slug). [zone] is used for the dates shown.
     */
    fun render(
        data: ReaderData,
        exportedOn: String,
        bookOrder: (String) -> Int? = { null },
        bookName: (String) -> String? = { null },
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val head = "# Reading His Word — my notes\n\nExported $exportedOn. ${ExportFormat.LICENSE}\n"
        return build(data.marks.values, head, noteLabel = null, bookOrder, bookName, zone)
    }

    /**
     * Only the marks in [keys], opening with a few lines that tell a reader who has never seen the app (a person or
     * an AI chat) what is quoted and what the reader wrote. Each note is labelled, so the two can't be confused.
     */
    fun renderForSharing(
        data: ReaderData,
        keys: Set<String>,
        bookOrder: (String) -> Int? = { null },
        bookName: (String) -> String? = { null },
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = build(data.marks.filterKeys { it in keys }.values, SHARE_HEAD, noteLabel = "**My note:** ", bookOrder, bookName, zone)

    private const val SHARE_HEAD = "# My Bible study notes\n\n" +
        "From the Reading His Word app (readinghisword.com). Each item is headed by its Bible passage or lesson. " +
        "Lines starting with \">\" quote the Bible (version in parentheses) or a lesson outline. " +
        "Text after \"My note:\" is what I wrote.\n"

    private fun build(
        marks: Collection<MarkRec>,
        head: String,
        noteLabel: String?,
        bookOrder: (String) -> Int?,
        bookName: (String) -> String?,
        zone: ZoneId,
    ): String {
        val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US).withZone(zone)
        val live = marks.filter { !it.isDeleted && it.hasContent }
        val sb = StringBuilder()
        sb.append(head)
        if (live.isEmpty()) {
            sb.append("\nNo bookmarks, highlights or notes yet.\n")
            return sb.toString()
        }

        fun item(m: MarkRec, heading: String) {
            sb.append("\n#### ").append(heading.trim()).append("\n\n")
            val quote = m.s("text").ifEmpty { m.s("snip") }
            if (quote.isNotBlank()) {
                val src = m.s("textId").takeIf { it.isNotBlank() && m.s("text").isNotBlank() }?.let { " ($it)" }.orEmpty()
                quote.trim().lines().forEachIndexed { i, line ->
                    sb.append("> ").append(line)
                    if (i == quote.trim().lines().lastIndex) sb.append(src)
                    sb.append('\n')
                }
                sb.append('\n')
            }
            val flags = listOfNotNull(
                m.s("hl").takeIf { it.isNotEmpty() }?.let { "Highlight: $it" },
                "Bookmarked".takeIf { (m.site["bm"] as? JsonPrimitive)?.booleanOrNull == true },
                if (m.updatedAt > 0) dateFmt.format(Instant.ofEpochMilli(m.updatedAt)) else null,
            )
            if (flags.isNotEmpty()) sb.append('*').append(flags.joinToString(" · ")).append("*\n")
            if (m.tags.isNotEmpty()) sb.append("Tags: ").append(m.tags.joinToString(", ")).append('\n')
            val note = m.s("note")
            if (note.isNotBlank()) sb.append('\n').append(noteLabel.orEmpty()).append(note.trim()).append('\n')
        }

        // Bible: v:<book>/<c>/<v> and vr:<book>/<c1>:<v1>-<c2>:<v2>
        data class VerseRef(val book: String, val c: Int, val v: Int)
        fun verseRef(key: String): VerseRef? {
            val body = when {
                key.startsWith("v:") -> key.removePrefix("v:")
                key.startsWith("vr:") -> key.removePrefix("vr:").replaceFirst(':', '/').substringBefore('-')
                else -> return null
            }
            val p = body.split('/')
            return VerseRef(p[0], p.getOrNull(1)?.toIntOrNull() ?: 0, p.getOrNull(2)?.toIntOrNull() ?: 0)
        }
        val verses = live.mapNotNull { m -> verseRef(m.key)?.let { it to m } }
        if (verses.isNotEmpty()) {
            sb.append("\n## Bible\n")
            verses.groupBy { it.first.book }
                .toSortedMap(compareBy<String>({ bookOrder(it) ?: Int.MAX_VALUE }, { it }))
                .forEach { (book, list) ->
                    val name = bookName(book) ?: book
                    sb.append("\n### ").append(name).append('\n')
                    list.sortedWith(compareBy({ it.first.c }, { it.first.v }, { it.second.key })).forEach { (r, m) ->
                        item(m, m.s("label").ifEmpty { "$name ${r.c}:${r.v}" })
                    }
                }
        }

        // Lessons: l:<id> and the outline's sections o:<id>:<n>
        fun lessonOf(key: String) = when {
            key.startsWith("l:") -> key.removePrefix("l:")
            key.startsWith("o:") -> key.removePrefix("o:").substringBeforeLast(':')
            else -> null
        }
        val lessons = live.mapNotNull { m -> lessonOf(m.key)?.let { it to m } }
        if (lessons.isNotEmpty()) {
            sb.append("\n## Lessons\n")
            lessons.groupBy({ it.first }, { it.second }).entries
                .sortedBy { (_, ms) -> ms.firstNotNullOfOrNull { it.s("label").ifEmpty { null } } ?: "" }
                .forEach { (id, ms) ->
                    val title = ms.firstNotNullOfOrNull { it.s("label").ifEmpty { null } } ?: id
                    sb.append("\n### ").append(title).append('\n')
                    ms.sortedBy { if (it.key.startsWith("l:")) -1 else it.key.substringAfterLast(':').toIntOrNull() ?: 0 }.forEach { m ->
                        item(m, if (m.key.startsWith("l:")) "The lesson" else "Section ${(m.key.substringAfterLast(':').toIntOrNull() ?: 0) + 1}")
                    }
                }
        }

        val other = live.filter { verseRef(it.key) == null && lessonOf(it.key) == null }.sortedBy { it.key }
        if (other.isNotEmpty()) {
            sb.append("\n## Other notes\n")
            other.forEach { m -> item(m, m.s("label").ifEmpty { m.key }) }
        }
        return sb.toString()
    }

    private fun MarkRec.s(k: String) = (site[k] as? JsonPrimitive)?.content.orEmpty()
}

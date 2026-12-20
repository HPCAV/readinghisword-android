package com.readinghisword.app.userdata

/**
 * Merging two copies of the reader's data (an import now, the sync folder in Phase 5). A pure function:
 * no clock, no IO, no device of its own, so every device that merges the same copies gets the same result.
 *
 * The rule (docs/kit/05, the same as the website's): per key, the newer change wins; a tombstone (soft
 * delete) wins over an older edit and over an edit at the same moment; remaining ties go to the larger
 * deviceId, then to the record's content, so the choice never depends on which side is "local".
 * Read marks keep the earliest date when both sides say "read".
 *
 * Why it converges: for every table but `read` the result is the maximum of a total order, which is
 * commutative, associative and idempotent. For `read`, the winner is chosen the same way and its date is
 * the minimum over the live copies it met; the minimum is itself commutative, associative and idempotent,
 * so devices that have seen the same copies agree. (One known approximation: a date from before an
 * un-read can survive if that copy meets the later re-read before it meets the un-read. Only the date is
 * affected, never whether the lesson counts as read.)
 */
object UserDataMerge {
    data class Summary(val added: Int = 0, val updated: Int = 0, val deleted: Int = 0, val conflicts: Int = 0) {
        val changed: Boolean get() = added + updated + deleted > 0
    }

    data class Outcome(val data: ReaderData, val summary: Summary)

    /** The time a record last changed: its update, or its deletion if that was later. */
    private fun stamp(r: Versioned) = maxOf(r.updatedAt, r.deletedAt ?: Long.MIN_VALUE)

    /** Total order on versions of one key: later change, then tombstone over live, then deviceId, then content. */
    fun compare(a: Versioned, b: Versioned): Int {
        stamp(a).compareTo(stamp(b)).let { if (it != 0) return it }
        a.isDeleted.compareTo(b.isDeleted).let { if (it != 0) return it }
        a.deviceId.compareTo(b.deviceId).let { if (it != 0) return it }
        return a.canonical().compareTo(b.canonical())
    }

    fun <T : Versioned> winner(a: T, b: T): T = if (compare(a, b) >= 0) a else b

    private fun joinRead(a: ReadRec, b: ReadRec): ReadRec {
        val w = winner(a, b)
        return if (!a.isDeleted && !b.isDeleted) w.copy(readOn = minOf(a.readOn, b.readOn)) else w
    }

    private class Counter {
        var added = 0
        var updated = 0
        var deleted = 0
        var conflicts = 0
    }

    private fun <T : Versioned> mergeMap(
        local: Map<String, T>,
        incoming: Map<String, T>,
        join: (T, T) -> T,
        sameContent: (T, T) -> Boolean,
        count: Counter?,
    ): Map<String, T> {
        if (incoming.isEmpty()) return local
        val out = local.toMutableMap()
        incoming.forEach { (k, inc) ->
            val cur = local[k]
            if (cur == null) {
                out[k] = inc
                if (!inc.isDeleted) count?.let { it.added++ }
                return@forEach
            }
            val r = join(cur, inc)
            out[k] = r
            if (count == null) return@forEach
            when {
                sameContent(r, cur) -> if (!sameContent(inc, cur)) count.conflicts++
                r.isDeleted && !cur.isDeleted -> count.deleted++
                !r.isDeleted && cur.isDeleted -> count.added++
                else -> count.updated++
            }
        }
        return out
    }

    /**
     * Merges [incoming] into [local]. The data part is symmetric: merge(a, b).data == merge(b, a).data.
     * The summary counts, from [local]'s side, marks, read marks, plans and collections that are new, changed,
     * deleted, or where [local] kept its own newer version over a different incoming one (conflicts).
     */
    fun merge(local: ReaderData, incoming: ReaderData): Outcome {
        val c = Counter()
        val data = ReaderData(
            marks = mergeMap(local.marks, incoming.marks, ::winner, { a, b -> a.isDeleted == b.isDeleted && a.site == b.site && a.tags == b.tags }, c),
            read = mergeMap(local.read, incoming.read, ::joinRead, { a, b -> a.isDeleted == b.isDeleted && (a.isDeleted || a.readOn == b.readOn) }, c),
            plans = mergeMap(local.plans, incoming.plans, ::winner, { a, b -> a.isDeleted == b.isDeleted && a.plan == b.plan && a.active == b.active }, c),
            history = mergeMap(local.history, incoming.history, ::winner, { a, b -> a == b }, null),
            collections = mergeMap(local.collections, incoming.collections, ::winner, { a, b -> a.isDeleted == b.isDeleted && a.name == b.name && a.items == b.items }, c),
            settings = mergeMap(local.settings, incoming.settings, ::winner, { a, b -> a == b }, null),
        )
        return Outcome(data, Summary(c.added, c.updated, c.deleted, c.conflicts))
    }
}

package com.readinghisword.app.userdata

import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class UserDataMergeTest {
    private fun mark(key: String, note: String, ts: Long, dev: String, deleted: Long? = null) =
        MarkRec(key, "id-$key", TestData.site("t" to "verse", "label" to key, "note" to note), emptyList(), 1, ts, deleted, dev)

    private fun data(vararg m: MarkRec) = ReaderData(marks = m.associateBy { it.key })

    @Test
    fun newerEditWins() {
        val local = data(mark("v:a/1/1", "old", 100, "dev-a"))
        val incoming = data(mark("v:a/1/1", "new", 200, "dev-b"), mark("v:a/1/2", "added", 50, "dev-b"))
        val out = UserDataMerge.merge(local, incoming)
        assertEquals("new", out.data.marks.getValue("v:a/1/1").site["note"]!!.jsonPrimitive.content)
        assertEquals(UserDataMerge.Summary(added = 1, updated = 1), out.summary)
        // From the other side, the newer local edit is kept and counted as a conflict.
        val back = UserDataMerge.merge(incoming, local)
        assertEquals(out.data, back.data)
        assertEquals(UserDataMerge.Summary(added = 0, updated = 0, conflicts = 1), back.summary)
    }

    @Test
    fun tombstoneWinsOverOlderEditAndTies() {
        val edit = mark("v:a/1/1", "edited", 100, "dev-z")
        val del = mark("v:a/1/1", "before", 100, "dev-a", deleted = 100)
        assertTrue(UserDataMerge.merge(data(edit), data(del)).data.marks.getValue("v:a/1/1").isDeleted)
        assertTrue(UserDataMerge.merge(data(del), data(edit)).data.marks.getValue("v:a/1/1").isDeleted)
        val olderEdit = mark("v:a/1/1", "edited", 99, "dev-z")
        assertTrue(UserDataMerge.merge(data(olderEdit), data(del)).data.marks.getValue("v:a/1/1").isDeleted)
        assertEquals(1, UserDataMerge.merge(data(olderEdit), data(del)).summary.deleted)
        // A newer edit beats an older delete (the reader changed it again later).
        val newerEdit = mark("v:a/1/1", "again", 101, "dev-z")
        assertFalse(UserDataMerge.merge(data(del), data(newerEdit)).data.marks.getValue("v:a/1/1").isDeleted)
    }

    @Test
    fun sameTimeGoesToTheLargerDeviceId() {
        val a = mark("v:a/1/1", "from a", 100, "aaaa")
        val b = mark("v:a/1/1", "from b", 100, "bbbb")
        assertEquals("from b", UserDataMerge.merge(data(a), data(b)).data.marks.getValue("v:a/1/1").site["note"]!!.jsonPrimitive.content)
        assertEquals("from b", UserDataMerge.merge(data(b), data(a)).data.marks.getValue("v:a/1/1").site["note"]!!.jsonPrimitive.content)
    }

    @Test
    fun readKeepsTheEarliestDate() {
        val a = ReaderData(read = mapOf("l:x" to ReadRec("l:x", "1", "2026-12-10", 5, 5, null, "a")))
        val b = ReaderData(read = mapOf("l:x" to ReadRec("l:x", "2", "2026-12-01", 9, 9, null, "b")))
        assertEquals("2026-12-01", UserDataMerge.merge(a, b).data.read.getValue("l:x").readOn)
        assertEquals("2026-12-01", UserDataMerge.merge(b, a).data.read.getValue("l:x").readOn)
        assertEquals(UserDataMerge.merge(a, b).data, UserDataMerge.merge(b, a).data)
        // A later un-read wins over both.
        val c = ReaderData(read = mapOf("l:x" to ReadRec("l:x", "1", "2026-12-10", 5, 20, 20, "a")))
        assertTrue(UserDataMerge.merge(UserDataMerge.merge(a, b).data, c).data.read.getValue("l:x").isDeleted)
    }

    @Test
    fun mergeIsCommutativeIdempotentAndAssociative() {
        repeat(300) { seed ->
            val r = Random(seed)
            val x = randomData(r, "dev-a")
            val y = randomData(r, "dev-b")
            val z = randomData(r, "dev-c")
            fun m(p: ReaderData, q: ReaderData) = UserDataMerge.merge(p, q).data
            assertEquals("commutative ($seed)", m(x, y), m(y, x))
            assertEquals("idempotent ($seed)", m(x, y), m(m(x, y), y))
            assertEquals("idempotent ($seed)", m(x, y), m(m(x, y), x))
            val left = m(m(x, y), z)
            val right = m(x, m(y, z))
            // Everything but read dates is exactly associative; read marks always agree on read / not read.
            assertEquals("associative marks ($seed)", left.marks, right.marks)
            assertEquals("associative plans ($seed)", left.plans, right.plans)
            assertEquals("associative read state ($seed)", left.read.mapValues { it.value.isDeleted }, right.read.mapValues { it.value.isDeleted })
        }
    }

    /**
     * Two devices that edit, delete and restore the same items, then sync through a folder of per-device files
     * (each file is a real export, written and read back as JSON), in either order: both end with the same data,
     * and the same data whichever device synced first.
     */
    @Test
    fun twoDevicesConvergeInAnyOrder() {
        repeat(200) { seed ->
            val results = listOf(listOf("A", "B", "A"), listOf("B", "A", "B"), listOf("A", "B", "A", "B")).map { order ->
                val r = Random(seed)
                val sim = Sim()
                sim.edit("A", r, 12)
                sim.edit("B", r, 12)
                order.forEach { sim.sync(it) }
                assertEquals("seed $seed, order $order", sim.local.getValue("A"), sim.local.getValue("B"))
                // Then more edits on both, and two more syncs.
                sim.edit("A", r, 6)
                sim.edit("B", r, 6)
                order.forEach { sim.sync(it) }
                assertEquals("seed $seed, order $order, round 2", sim.local.getValue("A"), sim.local.getValue("B"))
                sim.local.getValue("A")
            }
            assertEquals("seed $seed: same result whichever device syncs first", results[0], results[1])
            assertEquals("seed $seed", results[0], results[2])
        }
    }

    private class Sim {
        val local = mutableMapOf("A" to ReaderData(), "B" to ReaderData())
        val files = mutableMapOf<String, String>()
        private var clock = 1_000L

        fun edit(dev: String, r: Random, n: Int) {
            val devId = if (dev == "A") "device-aaaa" else "device-bbbb"
            var d = local.getValue(dev)
            repeat(n) {
                // Times sometimes collide between devices, to exercise the tie-breaks.
                clock += r.nextInt(0, 3)
                val now = clock
                val key = KEYS[r.nextInt(KEYS.size)]
                val cur = d.marks[key]
                d = when (r.nextInt(5)) {
                    0, 1 -> d.copy(marks = d.marks + (key to MarkRec(key, cur?.id ?: "$dev-$key", TestData.site("t" to "verse", "note" to "$dev@$now"), emptyList(), cur?.createdAt ?: now, now, null, devId)))
                    2 -> if (cur != null && !cur.isDeleted) d.copy(marks = d.marks + (key to cur.copy(updatedAt = now, deletedAt = now, deviceId = devId))) else d
                    3 -> {
                        val rk = READS[r.nextInt(READS.size)]
                        val rc = d.read[rk]
                        val rec = if (rc == null || rc.isDeleted) ReadRec(rk, rc?.id ?: "$dev-$rk", "2026-12-%02d".format(r.nextInt(1, 28)), now, now, null, devId)
                        else rc.copy(updatedAt = now, deletedAt = now, deviceId = devId)
                        d.copy(read = d.read + (rk to rec))
                    }
                    else -> {
                        val p = d.currentPlan
                        if (p != null && r.nextBoolean()) d.copy(plans = d.plans + (p.id to p.copy(updatedAt = now, deletedAt = now, active = false, deviceId = devId)))
                        else d.copy(plans = d.plans + ("$dev-plan-$now" to PlanRec("$dev-plan-$now", TestData.site("series" to "s$now"), true, now, now, null, devId)))
                    }
                }
            }
            local[dev] = d
        }

        /** Phase 5's sync: merge every device file in the folder, then write this device's own file. */
        fun sync(dev: String) {
            var d = local.getValue(dev)
            files.values.forEach { text -> d = UserDataMerge.merge(d, ExportFormat.decode(ExportFormat.parse(text)).data).data }
            local[dev] = d
            files[dev] = ExportFormat.toText(ExportFormat.encode(d, dev, "2026-12-20T00:00:00Z"))
        }

        companion object {
            val KEYS = listOf("v:genesis/1/1", "v:genesis/1/2", "l:lesson1", "o:lesson1:0", "v:john/3/16")
            val READS = listOf("l:lesson1", "l:lesson2", "ch:genesis/1")
        }
    }

    private fun randomData(r: Random, dev: String): ReaderData {
        val keys = listOf("k1", "k2", "k3", "k4")
        fun ts() = r.nextLong(1, 6)
        val marks = keys.filter { r.nextBoolean() }.associateWith { k ->
            val t = ts()
            MarkRec(k, "id-$k", TestData.site("note" to "n${r.nextInt(3)}"), emptyList(), 1, t, if (r.nextInt(3) == 0) t else null, if (r.nextBoolean()) dev else "dev-x")
        }
        val read = keys.filter { r.nextBoolean() }.associateWith { k ->
            val t = ts()
            ReadRec(k, "r-$k", "2026-12-0${r.nextInt(1, 9)}", 1, t, if (r.nextInt(3) == 0) t else null, dev)
        }
        val plans = keys.filter { r.nextBoolean() }.associateWith { k ->
            val t = ts()
            PlanRec(k, TestData.site("series" to "s${r.nextInt(2)}"), r.nextBoolean(), 1, t, if (r.nextInt(3) == 0) t else null, dev)
        }
        return ReaderData(marks = marks, read = read, plans = plans)
    }
}

package com.readinghisword.app.userdata

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.readinghisword.app.userdata.db.UserDataDb
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Room schema tests (docs/kit/05: "Room migration tests for every schema version"). Version 1 is the first
 * schema: the test builds it from the exported app/schemas/…/1.json, writes rows the way the SQL would, and
 * checks that Room opens it, validates the schema and reads the rows. Each later version adds a
 * `migrate1To2`-style test here that runs [UserDataDb.MIGRATIONS] with runMigrationsAndValidate.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class UserDataMigrationTest {
    private val db = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), UserDataDb::class.java)

    @Test
    fun version1OpensFromItsExportedSchema() {
        helper.createDatabase(db, 1).apply {
            execSQL(
                "INSERT INTO mark (`key`, id, kind, bm, hl, note, quote, label, tags, site, createdAt, updatedAt, deletedAt, deviceId) " +
                    "VALUES ('v:john/3/16', 'id1', 'verse', 1, 'yellow', 'For God so loved', '', 'John 3:16', '[\"gospel\"]', " +
                    "'{\"t\":\"verse\",\"label\":\"John 3:16\",\"bm\":true,\"hl\":\"yellow\",\"note\":\"For God so loved\"}', 1, 2, NULL, 'dev')",
            )
            execSQL("INSERT INTO read (`key`, id, readOn, createdAt, updatedAt, deletedAt, deviceId) VALUES ('l:abc', 'r1', '2026-12-01', 1, 1, NULL, 'dev')")
            execSQL(
                "INSERT INTO plan (id, type, series, startLessonId, pace, startedOn, active, json, createdAt, updatedAt, deletedAt, deviceId) " +
                    "VALUES ('p1', 'series', 'ruth', 'abc', 'daily', '2026-12-01', 1, '{\"series\":\"ruth\"}', 1, 1, NULL, 'dev')",
            )
            close()
        }
        helper.runMigrationsAndValidate(db, UserDataDb.VERSION, true, *UserDataDb.MIGRATIONS).close()

        val room = androidx.room.Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, UserDataDb::class.java, db,
        ).addMigrations(*UserDataDb.MIGRATIONS).build()
        try {
            runBlocking {
                val marks = room.dao().marks()
                assertEquals("For God so loved", marks.single().note)
                assertEquals(listOf("gospel"), com.readinghisword.app.userdata.db.Rows.mark(marks.single()).tags)
                assertEquals("2026-12-01", room.dao().reads().single().readOn)
                assertEquals("ruth", room.dao().plans().single().series)
            }
        } finally {
            room.close()
        }
    }
}

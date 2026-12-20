package com.readinghisword.app.userdata.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert

/*
 * userdata.db (docs/kit/05-USER-DATA-AND-SYNC.md). Every row carries id (UUID), createdAt, updatedAt
 * (epoch ms, device clock), deletedAt (null, or the time of a soft delete: a tombstone) and deviceId (the
 * install that last changed it, for tie-breaks when merging). List-valued columns (tags, items) and the
 * site's own objects are kept as JSON text, so no type converters are needed.
 *
 * Schema changes: bump the version, add a Migration in [UserDataDb.MIGRATIONS], and a test in
 * UserDataMigrationTest. Room writes app/schemas/<db>/<version>.json at build time; commit it.
 */

/** A bookmark, highlight or note. One row per key; the key format is the website's (see [com.readinghisword.app.userdata.UserDataStore]). */
@Entity(tableName = "mark", indices = [Index("deletedAt")])
data class MarkEntity(
    @PrimaryKey val key: String,
    val id: String,
    /** verse / lesson / section / word / sermon. */
    val kind: String,
    val bm: Boolean,
    /** "" (none), yellow, green, blue, rose. */
    val hl: String,
    val note: String,
    /** The snippet the mark is attached to (outline text or a free Bible version's verse; never licensed text). */
    val quote: String,
    val label: String,
    /** JSON array of strings. */
    val tags: String,
    /** The website's mark object (t, lesson, sec, snip, label, href, ref, text, textId, …) as JSON, so exports stay lossless. */
    val site: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deviceId: String,
)

/** A lesson (`l:<docId>`) or Bible chapter (`ch:<book-slug>/<c>`) the reader has read. */
@Entity(tableName = "read")
data class ReadEntity(
    @PrimaryKey val key: String,
    val id: String,
    /** YYYY-MM-DD. */
    val readOn: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deviceId: String,
)

/** A reading plan. The website's plan object is kept whole in [json]; the other columns mirror it for queries. */
@Entity(tableName = "plan")
data class PlanEntity(
    @PrimaryKey val id: String,
    /** series / mcheyne / custom. */
    val type: String,
    val series: String,
    val startLessonId: String,
    /** daily / weekly / self. */
    val pace: String,
    val startedOn: String,
    val active: Boolean,
    val json: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deviceId: String,
)

/** Last-read position per screen (route), capped; one row per target. */
@Entity(tableName = "history", indices = [Index("openedAt")])
data class HistoryEntity(
    @PrimaryKey val target: String,
    val id: String,
    val title: String,
    val openedAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deviceId: String,
)

/** A named list of mark keys (a teacher's lesson-prep folder). */
@Entity(tableName = "collection")
data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** JSON array of mark keys. */
    val items: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deviceId: String,
)

/** Reader settings, key → JSON value. Keys starting with `device.` belong to this install and are never exported. */
@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val id: String,
    val value: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deviceId: String,
)

@Dao
interface UserDataDao {
    @Query("SELECT * FROM mark") suspend fun marks(): List<MarkEntity>
    @Query("SELECT * FROM read") suspend fun reads(): List<ReadEntity>
    @Query("SELECT * FROM plan") suspend fun plans(): List<PlanEntity>
    @Query("SELECT * FROM history") suspend fun history(): List<HistoryEntity>
    @Query("SELECT * FROM collection") suspend fun collections(): List<CollectionEntity>
    @Query("SELECT * FROM settings") suspend fun settings(): List<SettingEntity>
    @Query("SELECT value FROM settings WHERE `key` = :key") suspend fun setting(key: String): String?

    @Upsert suspend fun upsertMarks(rows: List<MarkEntity>)
    @Upsert suspend fun upsertReads(rows: List<ReadEntity>)
    @Upsert suspend fun upsertPlans(rows: List<PlanEntity>)
    @Upsert suspend fun upsertHistory(rows: List<HistoryEntity>)
    @Upsert suspend fun upsertCollections(rows: List<CollectionEntity>)
    @Upsert suspend fun upsertSettings(rows: List<SettingEntity>)

    @Query("DELETE FROM mark WHERE `key` IN (:keys)") suspend fun deleteMarks(keys: List<String>)
    @Query("DELETE FROM read WHERE `key` IN (:keys)") suspend fun deleteReads(keys: List<String>)
    @Query("DELETE FROM plan WHERE id IN (:ids)") suspend fun deletePlans(ids: List<String>)
    @Query("DELETE FROM history WHERE target IN (:targets)") suspend fun deleteHistory(targets: List<String>)
    @Query("DELETE FROM collection WHERE id IN (:ids)") suspend fun deleteCollections(ids: List<String>)
    @Query("DELETE FROM settings WHERE `key` IN (:keys)") suspend fun deleteSettings(keys: List<String>)

    @Transaction
    suspend fun apply(c: RowChanges) {
        // SQLite caps the number of bound parameters; deletes go in chunks.
        c.deleteMarks.chunked(500).forEach { deleteMarks(it) }
        c.deleteReads.chunked(500).forEach { deleteReads(it) }
        c.deletePlans.chunked(500).forEach { deletePlans(it) }
        c.deleteHistory.chunked(500).forEach { deleteHistory(it) }
        c.deleteCollections.chunked(500).forEach { deleteCollections(it) }
        c.deleteSettings.chunked(500).forEach { deleteSettings(it) }
        if (c.marks.isNotEmpty()) upsertMarks(c.marks)
        if (c.reads.isNotEmpty()) upsertReads(c.reads)
        if (c.plans.isNotEmpty()) upsertPlans(c.plans)
        if (c.history.isNotEmpty()) upsertHistory(c.history)
        if (c.collections.isNotEmpty()) upsertCollections(c.collections)
        if (c.settings.isNotEmpty()) upsertSettings(c.settings)
    }
}

/** Rows to write and keys to remove, applied in one transaction. */
data class RowChanges(
    val marks: List<MarkEntity> = emptyList(),
    val reads: List<ReadEntity> = emptyList(),
    val plans: List<PlanEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val settings: List<SettingEntity> = emptyList(),
    val deleteMarks: List<String> = emptyList(),
    val deleteReads: List<String> = emptyList(),
    val deletePlans: List<String> = emptyList(),
    val deleteHistory: List<String> = emptyList(),
    val deleteCollections: List<String> = emptyList(),
    val deleteSettings: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = marks.isEmpty() && reads.isEmpty() && plans.isEmpty() && history.isEmpty() && collections.isEmpty() && settings.isEmpty() &&
            deleteMarks.isEmpty() && deleteReads.isEmpty() && deletePlans.isEmpty() && deleteHistory.isEmpty() &&
            deleteCollections.isEmpty() && deleteSettings.isEmpty()
}

@Database(
    entities = [MarkEntity::class, ReadEntity::class, PlanEntity::class, HistoryEntity::class, CollectionEntity::class, SettingEntity::class],
    version = UserDataDb.VERSION,
    exportSchema = true,
)
abstract class UserDataDb : RoomDatabase() {
    abstract fun dao(): UserDataDao

    companion object {
        const val VERSION = 1
        const val NAME = "userdata.db"

        /** Every schema change gets a Migration here (no destructive fallback: this is the reader's own data). */
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>()

        fun open(context: Context, name: String = NAME): UserDataDb =
            Room.databaseBuilder(context.applicationContext, UserDataDb::class.java, name)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}

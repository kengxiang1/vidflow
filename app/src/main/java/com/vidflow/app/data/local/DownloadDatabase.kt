package com.vidflow.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room type converters for custom data types stored in SQLite tables.
 */
class DownloadTypeConverters {
    @TypeConverter
    fun fromStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): DownloadStatus = runCatching {
        DownloadStatus.valueOf(value)
    }.getOrDefault(DownloadStatus.PENDING)
}

/**
 * Primary SQLite Room database for VidFlow.
 */
@Database(
    entities = [DownloadEntity::class],
    version = 2,
    exportSchema = false
)
@TypeConverters(DownloadTypeConverters::class)
abstract class DownloadDatabase : RoomDatabase() {

    abstract fun downloadDao(): DownloadDao

    companion object {
        const val DATABASE_NAME = "vidflow_downloads.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN last_position_ms INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN decoder_override TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN duration_ms INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}

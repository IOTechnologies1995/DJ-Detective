package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CaseHistoryEntity::class, BookmarkedSongEntity::class],
    version = 2,
    exportSchema = false
)
abstract class DjDetectiveDatabase : RoomDatabase() {
    abstract fun caseHistoryDao(): CaseHistoryDao
    abstract fun bookmarkedSongDao(): BookmarkedSongDao

    companion object {
        @Volatile
        private var instance: DjDetectiveDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bookmarked_songs` (
                        `songKey` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `releaseYear` TEXT NOT NULL,
                        `genre` TEXT NOT NULL,
                        `artworkUrl` TEXT,
                        `previewUrl` TEXT,
                        `spotifyUrl` TEXT,
                        `appleMusicUrl` TEXT,
                        `bookmarkedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`songKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): DjDetectiveDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DjDetectiveDatabase::class.java,
                    "dj_detective.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

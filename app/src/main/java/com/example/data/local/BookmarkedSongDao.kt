package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkedSongDao {
    @Query("SELECT * FROM bookmarked_songs ORDER BY bookmarkedAtMillis DESC")
    fun observeBookmarkedSongs(): Flow<List<BookmarkedSongEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(entity: BookmarkedSongEntity)

    @Query("DELETE FROM bookmarked_songs WHERE songKey = :songKey")
    suspend fun removeBookmark(songKey: String)
}

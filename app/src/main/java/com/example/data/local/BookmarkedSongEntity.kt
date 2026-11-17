package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarked_songs")
data class BookmarkedSongEntity(
    @PrimaryKey
    val songKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val releaseYear: String,
    val genre: String,
    val artworkUrl: String?,
    val previewUrl: String?,
    val spotifyUrl: String?,
    val appleMusicUrl: String?,
    val bookmarkedAtMillis: Long
)

package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "case_history")
data class CaseHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val queryLyrics: String,
    val searchedAtMillis: Long,
    val matchesJson: String,
    val webSourcesJson: String,
    val isPinned: Boolean = false
)

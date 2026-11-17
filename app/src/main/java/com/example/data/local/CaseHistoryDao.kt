package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CaseHistoryDao {
    @Query("SELECT * FROM case_history ORDER BY isPinned DESC, searchedAtMillis DESC")
    fun observeAllCases(): Flow<List<CaseHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCase(entity: CaseHistoryEntity): Long

    @Query("UPDATE case_history SET isPinned = :pinned WHERE id = :caseId")
    suspend fun updatePinned(caseId: Long, pinned: Boolean)

    @Query("DELETE FROM case_history WHERE id = :caseId")
    suspend fun deleteCase(caseId: Long)

    @Query("DELETE FROM case_history WHERE isPinned = 0")
    suspend fun clearUnpinnedCases()
}

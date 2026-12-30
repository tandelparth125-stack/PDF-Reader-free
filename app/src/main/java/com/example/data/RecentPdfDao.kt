package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentPdfDao {
    @Query("SELECT * FROM recent_pdfs ORDER BY isPinned DESC, lastOpenedAt DESC")
    fun observeAll(): Flow<List<RecentPdfEntity>>

    @Query("SELECT * FROM recent_pdfs WHERE uriString = :uriString LIMIT 1")
    suspend fun getByUri(uriString: String): RecentPdfEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RecentPdfEntity)

    @Query("UPDATE recent_pdfs SET lastPage = :page, lastOpenedAt = :timestamp WHERE uriString = :uriString")
    suspend fun updateProgress(uriString: String, page: Int, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE recent_pdfs SET isPinned = :isPinned WHERE uriString = :uriString")
    suspend fun updatePinned(uriString: String, isPinned: Boolean)

    @Query("DELETE FROM recent_pdfs WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)
}

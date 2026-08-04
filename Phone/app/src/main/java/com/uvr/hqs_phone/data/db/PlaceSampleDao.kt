package com.uvr.hqs_phone.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaceSampleDao {
    @Insert
    suspend fun insert(entity: PlaceSampleEntity): Long

    @Query("SELECT * FROM place_sample WHERE date = :date ORDER BY timestamp DESC")
    fun getByDateFlow(date: String): Flow<List<PlaceSampleEntity>>

    @Query("SELECT * FROM place_sample WHERE date = :date ORDER BY timestamp ASC")
    suspend fun getByDate(date: String): List<PlaceSampleEntity>

    @Query("SELECT * FROM place_sample WHERE isSynced = 0 ORDER BY date ASC, timestamp ASC")
    suspend fun getUnsynced(): List<PlaceSampleEntity>

    @Query("SELECT COUNT(*) FROM place_sample WHERE isSynced = 0")
    fun getUnsyncedCountFlow(): Flow<Int>

    @Query("SELECT COUNT(*) FROM place_sample WHERE date = :date")
    suspend fun countByDate(date: String): Int

    @Query("SELECT COUNT(*) FROM place_sample WHERE date = :date AND isSynced = 0")
    suspend fun countUnsyncedByDate(date: String): Int

    @Query("SELECT MAX(timestamp) FROM place_sample WHERE date = :date")
    suspend fun lastSampleTimestamp(date: String): Long?

    @Query("UPDATE place_sample SET isSynced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<Long>)

    @Query("DELETE FROM place_sample WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM place_sample WHERE isSynced = 1")
    suspend fun deleteSynced(): Int
}

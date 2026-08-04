package com.uvr.hqs_phone.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BleScanDao {
    @Insert
    suspend fun insert(entity: BleScanEntity): Long

    @Query("SELECT * FROM ble_scan WHERE date = :date ORDER BY timestamp DESC")
    fun getByDateFlow(date: String): Flow<List<BleScanEntity>>

    @Query("SELECT * FROM ble_scan WHERE date = :date ORDER BY timestamp ASC")
    suspend fun getByDate(date: String): List<BleScanEntity>

    @Query("SELECT * FROM ble_scan WHERE isSynced = 0 ORDER BY date ASC, timestamp ASC")
    suspend fun getUnsynced(): List<BleScanEntity>

    @Query("SELECT COUNT(*) FROM ble_scan WHERE isSynced = 0")
    fun getUnsyncedCountFlow(): Flow<Int>

    @Query("SELECT COUNT(*) FROM ble_scan WHERE date = :date")
    suspend fun countByDate(date: String): Int

    @Query("SELECT COUNT(*) FROM ble_scan WHERE date = :date AND isSynced = 0")
    suspend fun countUnsyncedByDate(date: String): Int

    @Query("SELECT MAX(timestamp) FROM ble_scan WHERE date = :date")
    suspend fun lastScanTimestamp(date: String): Long?

    @Query("UPDATE ble_scan SET isSynced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<Long>)

    @Query("DELETE FROM ble_scan WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ble_scan WHERE isSynced = 1")
    suspend fun deleteSynced(): Int
}

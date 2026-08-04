package com.uvr.hqs_phone.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class DurationSummary(
    val category: String,
    val name: String,
    val totalDuration: Long
)

@Dao
interface LifelogDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: LifelogEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNotDuplicate(entity: LifelogEntity): Long

    @Query("""
        SELECT COUNT(*) FROM lifelog
        WHERE category = 'DIGITAL'
          AND name = :googlePlayCategory
          AND researchPrimaryCategory = :researchPrimaryCategory
          AND secondaryTags = :secondaryTags
          AND startTime = :startTime
          AND endTime = :endTime
    """)
    suspend fun countMatchingDigitalSession(
        googlePlayCategory: String,
        researchPrimaryCategory: String,
        secondaryTags: String,
        startTime: Long,
        endTime: Long
    ): Int

    suspend fun insertDigitalIfAbsent(entity: LifelogEntity): Long {
        val exists = countMatchingDigitalSession(
            googlePlayCategory = entity.name,
            researchPrimaryCategory = entity.researchPrimaryCategory,
            secondaryTags = entity.secondaryTags,
            startTime = entity.startTime,
            endTime = entity.endTime
        ) > 0
        return if (exists) -1L else insertIfNotDuplicate(entity)
    }

    @Query("""
        SELECT COUNT(*) FROM lifelog
        WHERE category = 'SOCIAL'
          AND name = :name
          AND socialDirection = :socialDirection
          AND startTime = :startTime
          AND endTime = :endTime
    """)
    suspend fun countMatchingSocialSession(
        name: String,
        socialDirection: String,
        startTime: Long,
        endTime: Long
    ): Int

    suspend fun insertSocialIfAbsent(entity: LifelogEntity): Long {
        val exists = countMatchingSocialSession(
            name = entity.name,
            socialDirection = entity.socialDirection,
            startTime = entity.startTime,
            endTime = entity.endTime
        ) > 0
        return if (exists) -1L else insertIfNotDuplicate(entity)
    }

    @Update
    suspend fun update(entity: LifelogEntity)

    @Query("SELECT * FROM lifelog WHERE date = :date ORDER BY startTime DESC")
    fun getByDateFlow(date: String): Flow<List<LifelogEntity>>

    @Query("SELECT * FROM lifelog WHERE date = :date AND category = 'SOCIAL' ORDER BY startTime DESC")
    fun getSocialByDateFlow(date: String): Flow<List<LifelogEntity>>

    @Query("SELECT * FROM lifelog WHERE date = :date ORDER BY startTime DESC")
    suspend fun getByDate(date: String): List<LifelogEntity>

    @Query("SELECT * FROM lifelog ORDER BY startTime DESC")
    suspend fun getAll(): List<LifelogEntity>

    @Query("""
        SELECT category, name, SUM(duration) AS totalDuration
        FROM lifelog
        WHERE date = :date AND duration > 0
        GROUP BY category, name
        ORDER BY totalDuration DESC
    """)
    fun getSummaryByDateFlow(date: String): Flow<List<DurationSummary>>

    /** Finds the last open physical session (endTime=0) for a given activity name. */
    @Query("""
        SELECT * FROM lifelog
        WHERE category = 'PHYSICAL' AND name = :name AND endTime = 0
        ORDER BY startTime DESC LIMIT 1
    """)
    suspend fun getOpenPhysicalSession(name: String): LifelogEntity?

    /** Finds an unsynced physical session that ended recently enough to merge. */
    @Query("""
        SELECT * FROM lifelog
        WHERE category = 'PHYSICAL'
          AND name = :name
          AND endTime > 0
          AND isSynced = 0
          AND endTime >= :sinceMs
          AND endTime <= :beforeMs
        ORDER BY endTime DESC LIMIT 1
    """)
    suspend fun getRecentClosedPhysicalSession(
        name: String,
        sinceMs: Long,
        beforeMs: Long
    ): LifelogEntity?

    /** Deletes a row, used for physical sessions that are too short to keep. */
    @Query("DELETE FROM lifelog WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Count of all rows — used for phone_daily metadata. */
    @Query("SELECT COUNT(*) FROM lifelog WHERE date = :date")
    suspend fun countByDate(date: String): Int

    /** Count of unsynced rows for a date — used for phone_daily metadata. */
    @Query("SELECT COUNT(*) FROM lifelog WHERE date = :date AND isSynced = 0 AND duration > 0")
    suspend fun countUnsyncedByDate(date: String): Int

    @Query("SELECT MAX(startTime) FROM lifelog WHERE date = :date")
    suspend fun lastActiveTimestamp(date: String): Long?

    // ── Incremental Sync Queries ──────────────────────────────────────────

    /** All records that have not yet been uploaded to Firebase. */
    @Query("SELECT * FROM lifelog WHERE isSynced = 0 AND duration > 0 ORDER BY date ASC, startTime ASC")
    suspend fun getUnsynced(): List<LifelogEntity>

    /** Count of unsynced records — used for the Settings UI badge. */
    @Query("SELECT COUNT(*) FROM lifelog WHERE isSynced = 0 AND duration > 0")
    fun getUnsyncedCountFlow(): Flow<Int>

    /** Count of rows that have already been uploaded. */
    @Query("SELECT COUNT(*) FROM lifelog WHERE isSynced = 1")
    suspend fun countSynced(): Int

    /** Mark a specific set of record IDs as synced after successful upload. */
    @Query("UPDATE lifelog SET isSynced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<Long>)

    /** Deletes only rows that were successfully uploaded to Firebase. */
    @Query("DELETE FROM lifelog WHERE isSynced = 1")
    suspend fun deleteSynced(): Int

    /** Keep unsynced/current data locally, but prune synced old rows to save storage. */
    @Query("DELETE FROM lifelog WHERE isSynced = 1 AND date < :date")
    suspend fun deleteSyncedBefore(date: String)
}

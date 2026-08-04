package com.uvr.hqs_phone.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.ktx.storage
import com.google.firebase.storage.ktx.storageMetadata
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.data.db.BleScanEntity
import com.uvr.hqs_phone.data.db.LifelogDatabase
import com.uvr.hqs_phone.data.db.LifelogEntity
import com.uvr.hqs_phone.data.db.PlaceSampleEntity
import com.uvr.hqs_phone.util.KstTimeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * Central sync logic shared between [DailySyncWorker] (automatic) and
 * the manual "Sync Now" button in SettingsScreen.
 */
object SyncManager {

    private const val TAG = "SyncManager"
    private const val SOURCE_DEVICE = "phone"
    private const val STATUS_SUCCESS = "success"

    /**
     * Performs a full incremental sync cycle:
     * 1. Queries all unsynced records from Room.
     * 2. Groups them by date, uploads one CSV per date to Firebase Storage.
     * 3. On success, marks those records as synced in Room.
     * 4. Uploads phone_daily status metadata for affected dates and the requested date.
     *
     * @return success/failure details for the sync attempt.
     * @throws CancellationException when the caller cancels (e.g. withTimeout) —
     *   this is NOT swallowed so that the spinner always stops.
     */
    suspend fun sync(
        context: Context,
        requestedDate: String? = null,
        participantIdOverride: String? = null,
    ): SyncResult {
        val database = LifelogDatabase.getDatabase(context)
        val dao = database.lifelogDao()
        val bleDao = database.bleScanDao()
        val placeDao = database.placeSampleDao()
        val rawId = UserPreferences.getParticipantId(context)
        val participantId = participantIdOverride
            ?.takeIf { it.isNotBlank() }
            ?.let(UserPreferences::formattedParticipantId)
            ?: UserPreferences.formattedParticipantId(rawId)
        val today = KstTimeUtils.todayKstString()
        val previousCollectableDate = UserPreferences.previousCollectableExperimentDate(context)

        return try {
            ensureSignedIn()

            // ── 1. Fetch all unsynced closed records ───────────────────────
            val unsynced = dao.getUnsynced()
            val unsyncedBle = bleDao.getUnsynced()
            val unsyncedPlaces = placeDao.getUnsynced()
            Log.d(TAG, "Unsynced records: ${unsynced.size}, BLE scans: ${unsyncedBle.size}, places: ${unsyncedPlaces.size}")

            // ── 2. Group by date and upload two unified CSVs per date ──────
            val syncedIds = mutableListOf<Long>()
            val syncedBleIds = mutableListOf<Long>()
            val syncedPlaceIds = mutableListOf<Long>()
            var failureMessage: String? = null
            val byDate: Map<String, List<LifelogEntity>> = unsynced.groupBy { it.date }
            val bleByDate: Map<String, List<BleScanEntity>> = unsyncedBle.groupBy { it.date }
            val placeByDate: Map<String, List<PlaceSampleEntity>> = unsyncedPlaces.groupBy { it.date }
            val uploadDates = (byDate.keys + bleByDate.keys + placeByDate.keys).toSet()

            for (date in uploadDates) {
                val unsyncedRows = byDate[date].orEmpty()
                val unsyncedBleRows = bleByDate[date].orEmpty()
                val unsyncedPlaceRows = placeByDate[date].orEmpty()
                // Re-upload the full local snapshot for this date so overwriting
                // the Firebase CSV never drops rows from earlier sync batches.
                val rows = dao.getByDate(date).filter { it.duration > 0 }
                val bleRows = bleDao.getByDate(date)
                val placeRows = placeDao.getByDate(date)
                val upload = uploadCombinedDateCsv(
                    participantId = participantId,
                    date = date,
                    rows = rows,
                    bleRows = bleRows,
                    placeRows = placeRows,
                    context = context
                )
                when (upload) {
                    is UploadAttempt.Success -> {
                        syncedIds.addAll(unsyncedRows.map { it.id })
                        syncedBleIds.addAll(unsyncedBleRows.map { it.id })
                        syncedPlaceIds.addAll(unsyncedPlaceRows.map { it.id })
                        uploadCombinedUploadMetadata(participantId, date, rows, bleRows, placeRows, upload.upload)
                        Log.d(TAG, "Uploaded $date unified privacy-preserving phone data")
                    }
                    is UploadAttempt.Failure -> {
                        failureMessage = upload.failureMessage
                        Log.w(TAG, "Upload failed for $date, will retry next sync")
                    }
                }
            }

            // ── 3. Bulk-mark successfully uploaded records as synced ───────
            if (syncedIds.isNotEmpty()) {
                dao.markSynced(syncedIds)
                Log.d(TAG, "Marked ${syncedIds.size} records as synced")
            }
            if (syncedBleIds.isNotEmpty()) {
                bleDao.markSynced(syncedBleIds)
                Log.d(TAG, "Marked ${syncedBleIds.size} BLE scans as synced")
            }
            if (syncedPlaceIds.isNotEmpty()) {
                placeDao.markSynced(syncedPlaceIds)
                Log.d(TAG, "Marked ${syncedPlaceIds.size} place samples as synced")
            }

            // ── 4. Firestore phone daily status for affected dates ─────────
            val statusDates = (
                byDate.keys +
                    bleByDate.keys +
                    placeByDate.keys +
                    listOfNotNull(requestedDate, previousCollectableDate, today)
                ).toSet()
            statusDates.forEach { date ->
                uploadPhoneDailyStatus(participantId, date, dao, bleDao, placeDao)
            }

            failureMessage?.let { SyncResult.Failure(it) }
                ?: SyncResult.Success(syncedIds.size + syncedBleIds.size + syncedPlaceIds.size)

        } catch (e: CancellationException) {
            // Re-throw so withTimeout in MainViewModel can catch it and reset
            // the spinner. Swallowing CancellationException is a coroutines anti-pattern.
            Log.w(TAG, "Sync cancelled (timeout or manual cancel)")
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Sync error: ${e.message}", e)
            SyncResult.Failure(messageForException(e))
        }
    }

    /**
     * Builds a CSV for [rows] and uploads it to Firebase Storage.
     * Returns false on any error so the caller can skip marking those IDs.
     */
    private suspend fun uploadCombinedDateCsv(
        participantId: String,
        date: String,
        rows: List<LifelogEntity>,
        bleRows: List<BleScanEntity>,
        placeRows: List<PlaceSampleEntity>,
        context: Context
    ): UploadAttempt {
        return try {
            val fileName = "${participantId}_${date}_phone_data.csv"
            val csvFile = File(context.cacheDir, "sync_${date}_phone_data.csv")
            csvFile.bufferedWriter().use { writer ->
                writer.write(CSV_HEADER)
                timelineRows(rows, bleRows, placeRows).forEach { values ->
                    writer.write(values.joinToString(",") { it.toCsvValue() } + "\n")
                }
            }
            val storagePath = "backups/$participantId/PhoneSensorCollector/$fileName"
            val metadata = storageMetadata {
                contentType = "text/csv"
            }
            Firebase.storage.reference.child(storagePath)
                .putFile(Uri.fromFile(csvFile), metadata)
                .await()
            val result = UploadResult(
                fileName = fileName,
                storagePath = storagePath,
                fileSizeBytes = csvFile.length(),
                uploadedAtMs = System.currentTimeMillis(),
                variant = "privacy"
            )
            csvFile.delete()
            UploadAttempt.Success(result)
        } catch (e: CancellationException) {
            // Must re-throw so the timeout propagates up to the ViewModel
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "CSV upload failed for $date: ${e.message}", e)
            UploadAttempt.Failure(messageForException(e))
        }
    }

    private fun timelineRows(
        rows: List<LifelogEntity>,
        bleRows: List<BleScanEntity>,
        placeRows: List<PlaceSampleEntity>
    ): List<List<String>> {
        val timeline = mutableListOf<TimelineCsvRow>()
        rows.forEach { row ->
            timeline.add(
                TimelineCsvRow(recordTypeOrder = 0, timestamp = row.startTime) {
                    listOf(
                        row.date,
                        KstTimeUtils.formatEpochToCsv(row.startTime),
                        "lifelog",
                        row.category,
                        row.name,
                        row.appCategory,
                        row.researchPrimaryCategory,
                        row.secondaryTags,
                        row.socialDirection,
                        KstTimeUtils.formatEpochToCsv(row.startTime),
                        KstTimeUtils.formatEpochToCsv(row.endTime),
                        KstTimeUtils.formatDurationSeconds(row.duration),
                        KstTimeUtils.formatDurationMs(row.duration),
                        row.duration.toString(),
                    ) + List(14) { "" }
                }
            )
        }
        bleRows.forEach { row ->
            timeline.add(
                TimelineCsvRow(recordTypeOrder = 1, timestamp = row.timestamp) {
                    val rssiBands = row.rssiBandCounts()
                    listOf(
                        row.date,
                        KstTimeUtils.formatEpochToCsv(row.timestamp),
                        "ble_proximity",
                    ) + List(11) { "" } + listOf(
                        row.scanDurationSec.toString(),
                        rssiBands.total.toString(),
                        rssiBands.geMinus50.toString(),
                        rssiBands.minus60ToMinus51.toString(),
                        rssiBands.minus70ToMinus61.toString(),
                        rssiBands.minus80ToMinus71.toString(),
                        row.includedRssiValues(),
                        row.bluetoothEnabled.toString(),
                        row.scanSuccess.toString(),
                        row.failureReason,
                    ) + List(4) { "" }
                }
            )
        }
        placeRows.forEach { row ->
            timeline.add(
                TimelineCsvRow(recordTypeOrder = 2, timestamp = row.timestamp) {
                    listOf(
                        row.date,
                        KstTimeUtils.formatEpochToCsv(row.timestamp),
                        "place_label",
                    ) + List(21) { "" } + listOf(
                        row.placeLabel,
                        row.locationAvailable.toString(),
                        row.accuracyMeters.toString(),
                        row.reason
                    )
                }
            )
        }
        return timeline
            .sortedWith(compareBy<TimelineCsvRow> { it.recordTypeOrder }.thenBy { it.timestamp })
            .map { it.values() }
    }

    private suspend fun uploadCombinedUploadMetadata(
        participantId: String,
        date: String,
        rows: List<LifelogEntity>,
        bleRows: List<BleScanEntity>,
        placeRows: List<PlaceSampleEntity>,
        upload: UploadResult
    ) {
        val metadata = mapOf(
            "participantId" to participantId,
            "sourceDevice" to SOURCE_DEVICE,
            "fileName" to upload.fileName,
            "storagePath" to upload.storagePath,
            "fileSizeBytes" to upload.fileSizeBytes,
            "fileSizeMb" to upload.fileSizeBytes / (1024.0 * 1024.0),
            "collectionDate" to date,
            "variant" to upload.variant,
            "status" to STATUS_SUCCESS,
            "rowCount" to rows.size + bleRows.size + placeRows.size,
            "lifelogRows" to rows.size,
            "physicalRows" to rows.count { it.category == "PHYSICAL" },
            "digitalRows" to rows.count { it.category == "DIGITAL" },
            "socialRows" to rows.count { it.category == "SOCIAL" },
            "bleRows" to bleRows.size,
            "placeRows" to placeRows.size,
            "firstRecordTimestamp" to listOfNotNull(
                rows.minOfOrNull { it.startTime },
                bleRows.minOfOrNull { it.timestamp },
                placeRows.minOfOrNull { it.timestamp }
            ).minOrNull(),
            "lastRecordTimestamp" to listOfNotNull(
                rows.maxOfOrNull { it.endTime.takeIf { end -> end > 0L } ?: it.startTime },
                bleRows.maxOfOrNull { it.timestamp },
                placeRows.maxOfOrNull { it.timestamp }
            ).maxOrNull(),
            "uploadedAtMs" to upload.uploadedAtMs,
            "updatedAtMs" to upload.uploadedAtMs
        )

        Firebase.firestore
            .collection("users").document(participantId)
            .collection("phone_uploads").document(upload.fileName)
            .set(metadata, SetOptions.merge())
            .await()
    }

    private data class TimelineCsvRow(
        val recordTypeOrder: Int,
        val timestamp: Long,
        val values: () -> List<String>
    )

    private suspend fun uploadPhoneDailyStatus(
        participantId: String,
        date: String,
        dao: com.uvr.hqs_phone.data.db.LifelogDao,
        bleDao: com.uvr.hqs_phone.data.db.BleScanDao,
        placeDao: com.uvr.hqs_phone.data.db.PlaceSampleDao
    ) {
        val documentRef = Firebase.firestore
            .collection("users").document(participantId)
            .collection("phone_daily").document(date)
        val rowCount = dao.countByDate(date)
        val lastActive = dao.lastActiveTimestamp(date)
        val unsyncedCount = dao.countUnsyncedByDate(date)
        val bleRowCount = bleDao.countByDate(date)
        val bleUnsyncedCount = bleDao.countUnsyncedByDate(date)
        val lastBleScan = bleDao.lastScanTimestamp(date)
        val placeRowCount = placeDao.countByDate(date)
        val placeUnsyncedCount = placeDao.countUnsyncedByDate(date)
        val lastPlaceSample = placeDao.lastSampleTimestamp(date)
        val existing = documentRef.get().await()
        val previousRows = (existing.getLong("totalRows") ?: 0L).toInt()
        val previousLastActive = existing.getLong("lastActiveTimestamp") ?: 0L
        val effectiveRowCount = if (rowCount == 0 && previousRows > 0) previousRows else rowCount
        val effectiveLastActive = if ((lastActive ?: 0L) == 0L && previousLastActive > 0L) {
            previousLastActive
        } else {
            lastActive ?: 0L
        }
        val metadata = mapOf(
            "participantId" to participantId,
            "sourceDevice" to SOURCE_DEVICE,
            "date" to date,
            "totalRows" to effectiveRowCount,
            "unsyncedRows" to unsyncedCount,
            "bleRows" to bleRowCount,
            "bleUnsyncedRows" to bleUnsyncedCount,
            "lastBleScanTimestamp" to (lastBleScan ?: 0L),
            "placeRows" to placeRowCount,
            "placeUnsyncedRows" to placeUnsyncedCount,
            "lastPlaceSampleTimestamp" to (lastPlaceSample ?: 0L),
            "lastActiveTimestamp" to effectiveLastActive,
            "syncTimestamp" to System.currentTimeMillis()
        )
        // users/{P01}/phone_daily/{date}
        documentRef
            .set(metadata, SetOptions.merge())
            .await()
        Log.d(TAG, "Phone daily status uploaded for $participantId / $date")
    }

    private suspend fun ensureSignedIn() {
        val auth = Firebase.auth
        if (auth.currentUser != null) return
        auth.signInAnonymously().await()
        Log.i(TAG, "Firebase anonymous auth sign-in complete")
    }

    private data class UploadResult(
        val fileName: String,
        val storagePath: String,
        val fileSizeBytes: Long,
        val uploadedAtMs: Long,
        val variant: String
    )

    sealed class SyncResult {
        data class Success(val uploadedCount: Int) : SyncResult()
        data class Failure(val message: String) : SyncResult()
    }

    private sealed class UploadAttempt {
        data class Success(val upload: UploadResult) : UploadAttempt()
        data class Failure(val failureMessage: String) : UploadAttempt()
    }

    private fun messageForException(e: Exception): String {
        return when {
            e is StorageException && e.errorCode == StorageException.ERROR_NOT_AUTHORIZED ->
                "Firebase Storage permission denied. Check Storage rules for the phone_data.csv upload path."
            e is StorageException ->
                "Firebase Storage error: ${e.localizedMessage ?: e.message ?: "unknown error"}"
            else ->
                e.localizedMessage ?: e.message ?: "Unknown sync error"
        }
    }

    private const val CSV_HEADER =
        "Date,Timestamp (KST),Record Type,Category,Display Name,Google Play Category,Research Primary Category,Secondary Tags,Social Direction,Start Time (KST),End Time (KST),Duration (seconds),Duration (readable),Duration (ms),Scan Duration (sec),BLE Signal Count Included,RSSI Count >= -50 dBm,RSSI Count -60 to -51 dBm,RSSI Count -70 to -61 dBm,RSSI Count -80 to -71 dBm,RSSI Values Included,Bluetooth Enabled,Scan Success,Failure Reason,Place Label,Location Available,Accuracy (m),Reason\n"

    private fun String.toCsvValue(): String {
        val escaped = replace("\"", "\"\"")
        return "\"$escaped\""
    }
}

package com.uvr.hqs_phone.service

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import com.uvr.hqs_phone.data.db.BleScanEntity
import com.uvr.hqs_phone.data.db.LifelogDatabase
import com.uvr.hqs_phone.util.KstTimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

object BleProximityScanner {
    private const val TAG = "BleProximityScanner"
    private const val SCAN_DURATION_MS = 30_000L
    private const val SCAN_DURATION_SEC = 30

    suspend fun scanAndStore(
        context: Context,
        failureReasonPrefix: String = ""
    ) = withContext(Dispatchers.IO) {
        val result = scan(context.applicationContext, failureReasonPrefix)
        LifelogDatabase.getDatabase(context).bleScanDao().insert(result)
        Log.d(TAG, "BLE scan stored: success=${result.scanSuccess}, count=${result.deviceCountTotal}")
    }

    suspend fun storeFailure(context: Context, failureReason: String) = withContext(Dispatchers.IO) {
        val timestamp = System.currentTimeMillis()
        val date = KstTimeUtils.epochToKstDate(timestamp)
        LifelogDatabase.getDatabase(context).bleScanDao().insert(
            emptyResult(date, timestamp, bluetoothEnabled = isBluetoothEnabled(context), failureReason)
        )
    }

    private suspend fun scan(context: Context, failureReasonPrefix: String): BleScanEntity {
        val timestamp = System.currentTimeMillis()
        val date = KstTimeUtils.epochToKstDate(timestamp)

        if (!hasScanPermission(context)) {
            return emptyResult(date, timestamp, bluetoothEnabled = isBluetoothEnabled(context), prefixed(failureReasonPrefix, "missing_permission"))
        }

        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: return emptyResult(date, timestamp, bluetoothEnabled = false, prefixed(failureReasonPrefix, "bluetooth_unavailable"))
        if (!adapter.isEnabled) {
            return emptyResult(date, timestamp, bluetoothEnabled = false, prefixed(failureReasonPrefix, "bluetooth_disabled"))
        }
        val scanner = adapter.bluetoothLeScanner
            ?: return emptyResult(date, timestamp, bluetoothEnabled = true, prefixed(failureReasonPrefix, "scanner_unavailable"))

        val rssiByAddress = linkedMapOf<String, Int>()
        var callbackCount = 0
        val scanFailureCode = AtomicInteger(0)
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                callbackCount++
                val address = result.device?.address ?: return
                rssiByAddress[address] = result.rssi
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                callbackCount += results.size
                results.forEach { result ->
                    val address = result.device?.address ?: return@forEach
                    rssiByAddress[address] = result.rssi
                }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "BLE scan failed: $errorCode")
                scanFailureCode.set(errorCode)
            }
        }

        return try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                .setReportDelay(0L)
                .build()
            val filters = broadBackgroundFilters()
            scanner.startScan(filters, settings, callback)
            delay(SCAN_DURATION_MS)
            runCatching { scanner.flushPendingScanResults(callback) }
            scanner.stopScan(callback)
            val failureCode = scanFailureCode.get()
            if (failureCode != 0) {
                emptyResult(date, timestamp, bluetoothEnabled = true, prefixed(failureReasonPrefix, "scan_failed_$failureCode"))
            } else {
                Log.d(TAG, "BLE scan callbacks=$callbackCount unique=${rssiByAddress.size}")
                buildResult(date, timestamp, rssiByAddress.values.toList())
            }
        } catch (e: SecurityException) {
            emptyResult(date, timestamp, bluetoothEnabled = true, prefixed(failureReasonPrefix, "security_exception"))
        } catch (e: Exception) {
            Log.e(TAG, "BLE scan error: ${e.message}", e)
            try {
                scanner.stopScan(callback)
            } catch (_: Exception) {
                // Ignore cleanup failures.
            }
            emptyResult(date, timestamp, bluetoothEnabled = true, prefixed(failureReasonPrefix, "scan_error"))
        }
    }

    private fun buildResult(date: String, timestamp: Long, rssiValues: List<Int>): BleScanEntity {
        val geMinus50 = rssiValues.count { it >= -50 }
        val minus60ToMinus51 = rssiValues.count { it in -60..-51 }
        val minus70ToMinus61 = rssiValues.count { it in -70..-61 }
        val minus80ToMinus71 = rssiValues.count { it in -80..-71 }
        return BleScanEntity(
            date = date,
            timestamp = timestamp,
            scanDurationSec = SCAN_DURATION_SEC,
            deviceCountTotal = rssiValues.size,
            rssiCountGeMinus50 = geMinus50,
            rssiCountMinus60ToMinus51 = minus60ToMinus51,
            rssiCountMinus70ToMinus61 = minus70ToMinus61,
            rssiCountMinus80ToMinus71 = minus80ToMinus71,
            rssiValues = rssiValues.sortedDescending().joinToString(";"),
            bluetoothEnabled = true,
            scanSuccess = true
        )
    }

    private fun emptyResult(
        date: String,
        timestamp: Long,
        bluetoothEnabled: Boolean,
        failureReason: String
    ): BleScanEntity = BleScanEntity(
        date = date,
        timestamp = timestamp,
        scanDurationSec = 0,
        deviceCountTotal = 0,
        rssiCountGeMinus50 = 0,
        rssiCountMinus60ToMinus51 = 0,
        rssiCountMinus70ToMinus61 = 0,
        rssiCountMinus80ToMinus71 = 0,
        rssiValues = "",
        bluetoothEnabled = bluetoothEnabled,
        scanSuccess = false,
        failureReason = failureReason
    )

    private fun hasScanPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun isBluetoothEnabled(context: Context): Boolean =
        try {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }

    private fun broadBackgroundFilters(): List<ScanFilter> {
        val wildcardByte = byteArrayOf(0)
        val wildcardMask = byteArrayOf(0)
        val manufacturerIds = listOf(
            0x004C, // Apple
            0x0075, // Samsung
            0x00E0, // Google
            0x0006, // Microsoft
            0x0059, // Nordic Semiconductor
            0x000D, // Texas Instruments
            0x000F, // Broadcom
            0x00D7, // Qualcomm
        )
        val serviceUuids = listOf(
            "0000feaa-0000-1000-8000-00805f9b34fb", // Eddystone
            "0000fe2c-0000-1000-8000-00805f9b34fb", // Fast Pair
            "0000fef3-0000-1000-8000-00805f9b34fb",
            "0000fd6f-0000-1000-8000-00805f9b34fb",
        )
        return manufacturerIds.map { manufacturerId ->
            ScanFilter.Builder()
                .setManufacturerData(manufacturerId, wildcardByte, wildcardMask)
                .build()
        } + serviceUuids.map { uuid ->
            ScanFilter.Builder()
                .setServiceUuid(ParcelUuid.fromString(uuid))
                .build()
        }
    }

    private fun prefixed(prefix: String, reason: String): String =
        if (prefix.isBlank()) reason else "$prefix;$reason"
}

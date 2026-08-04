package com.uvr.hqs_phone.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ble_scan")
data class BleScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val timestamp: Long,
    val scanDurationSec: Int,
    val deviceCountTotal: Int,
    @ColumnInfo(defaultValue = "0")
    val rssiCountGeMinus50: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val rssiCountMinus60ToMinus51: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val rssiCountMinus70ToMinus61: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val rssiCountMinus80ToMinus71: Int = 0,
    val rssiValues: String,
    val bluetoothEnabled: Boolean,
    val scanSuccess: Boolean,
    val failureReason: String = "",
    @ColumnInfo(defaultValue = "0")
    val isSynced: Boolean = false
) {
    fun rssiBandCounts(): RssiBandCounts {
        val stored = RssiBandCounts(
            geMinus50 = rssiCountGeMinus50,
            minus60ToMinus51 = rssiCountMinus60ToMinus51,
            minus70ToMinus61 = rssiCountMinus70ToMinus61,
            minus80ToMinus71 = rssiCountMinus80ToMinus71
        )
        if (stored.total > 0 || rssiValues.isBlank()) return stored

        val values = rssiValues
            .split(";")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it >= -80 }

        return RssiBandCounts(
            geMinus50 = values.count { it >= -50 },
            minus60ToMinus51 = values.count { it in -60..-51 },
            minus70ToMinus61 = values.count { it in -70..-61 },
            minus80ToMinus71 = values.count { it in -80..-71 }
        )
    }

    fun includedRssiValues(): String =
        rssiValues
            .split(";")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it >= -80 }
            .sortedDescending()
            .joinToString(";")
}

data class RssiBandCounts(
    val geMinus50: Int,
    val minus60ToMinus51: Int,
    val minus70ToMinus61: Int,
    val minus80ToMinus71: Int
) {
    val total: Int
        get() = geMinus50 + minus60ToMinus51 + minus70ToMinus61 + minus80ToMinus71
}

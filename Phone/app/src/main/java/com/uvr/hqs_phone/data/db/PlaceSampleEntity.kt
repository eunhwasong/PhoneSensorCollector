package com.uvr.hqs_phone.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "place_sample")
data class PlaceSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val timestamp: Long,
    val placeLabel: String,
    val locationAvailable: Boolean,
    val accuracyMeters: Float,
    val reason: String,
    @ColumnInfo(defaultValue = "0")
    val isSynced: Boolean = false
)

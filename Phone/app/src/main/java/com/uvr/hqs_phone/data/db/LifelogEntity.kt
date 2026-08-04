package com.uvr.hqs_phone.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "lifelog",
    indices = [
        Index(
            value = [
                "category",
                "name",
                "researchPrimaryCategory",
                "secondaryTags",
                "socialDirection",
                "startTime",
                "endTime"
            ],
            unique = true
        )
    ]
)
data class LifelogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,           // "YYYY-MM-DD" in KST
    val category: String,       // "PHYSICAL" or "DIGITAL"
    val name: String,           // Safe display name, e.g. "WALKING", "Entertainment", "contact_001"
    val startTime: Long,        // Epoch ms
    val endTime: Long = 0L,     // Epoch ms; 0 = still open
    val duration: Long = 0L,    // endTime - startTime in ms
    @ColumnInfo(defaultValue = "0")
    val isSynced: Boolean = false, // false until successfully uploaded to Firebase
    @ColumnInfo(defaultValue = "")
    val rawName: String = "",       // Deprecated privacy-sensitive field. Kept empty.
    @ColumnInfo(defaultValue = "")
    val appPackageName: String = "", // Deprecated privacy-sensitive field. Kept empty.
    @ColumnInfo(defaultValue = "")
    val appCategory: String = "",    // Google Play category for DIGITAL only.
    @ColumnInfo(defaultValue = "")
    val researchPrimaryCategory: String = "",
    @ColumnInfo(defaultValue = "")
    val secondaryTags: String = "",
    @ColumnInfo(defaultValue = "")
    val socialDirection: String = "" // incoming/outgoing for SOCIAL calls
)

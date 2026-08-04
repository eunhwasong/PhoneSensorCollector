package com.uvr.hqs_phone.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [LifelogEntity::class, BleScanEntity::class, PlaceSampleEntity::class],
    version = 12,
    exportSchema = false
)
abstract class LifelogDatabase : RoomDatabase() {

    abstract fun lifelogDao(): LifelogDao
    abstract fun bleScanDao(): BleScanDao
    abstract fun placeSampleDao(): PlaceSampleDao

    companion object {
        @Volatile private var INSTANCE: LifelogDatabase? = null

        /**
         * Migration 1→2: adds the isSynced column (INTEGER, default 0 = false).
         * Uses ALTER TABLE so existing data is preserved.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lifelog ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lifelog ADD COLUMN rawName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE lifelog ADD COLUMN appPackageName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE lifelog ADD COLUMN appCategory TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE lifelog ADD COLUMN socialDirection TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    UPDATE lifelog
                    SET rawName = name,
                        appCategory = 'Other',
                        name = 'Other'
                    WHERE category = 'DIGITAL'
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    UPDATE lifelog
                    SET rawName = '',
                        name = 'contact_legacy'
                    WHERE category = 'SOCIAL'
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ble_scan (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        scanDurationSec INTEGER NOT NULL,
                        deviceCountTotal INTEGER NOT NULL,
                        deviceCountNear INTEGER NOT NULL,
                        deviceCountMid INTEGER NOT NULL,
                        deviceCountFar INTEGER NOT NULL,
                        rssiValues TEXT NOT NULL,
                        bluetoothEnabled INTEGER NOT NULL,
                        scanSuccess INTEGER NOT NULL,
                        failureReason TEXT NOT NULL,
                        isSynced INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS place_sample (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        placeLabel TEXT NOT NULL,
                        locationAvailable INTEGER NOT NULL,
                        accuracyMeters REAL NOT NULL,
                        reason TEXT NOT NULL,
                        isSynced INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ble_scan ADD COLUMN rssiCountGeMinus50 INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ble_scan ADD COLUMN rssiCountMinus60ToMinus51 INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ble_scan ADD COLUMN rssiCountMinus70ToMinus61 INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ble_scan ADD COLUMN rssiCountMinus80ToMinus71 INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    UPDATE lifelog
                    SET name = 'Social',
                        appCategory = 'Social'
                    WHERE category = 'DIGITAL'
                      AND appPackageName = 'com.instagram.barcelona'
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    UPDATE lifelog
                    SET name = CASE appPackageName
                            WHEN 'com.zhiliaoapp.musically' THEN 'Social'
                            WHEN 'com.twitter.android' THEN 'Social'
                            WHEN 'com.nhn.android.search' THEN 'Books & Reference'
                            WHEN 'net.daum.android.map' THEN 'Maps & Navigation'
                            ELSE name
                        END,
                        appCategory = CASE appPackageName
                            WHEN 'com.zhiliaoapp.musically' THEN 'Social'
                            WHEN 'com.twitter.android' THEN 'Social'
                            WHEN 'com.nhn.android.search' THEN 'Books & Reference'
                            WHEN 'net.daum.android.map' THEN 'Maps & Navigation'
                            ELSE appCategory
                        END
                    WHERE category = 'DIGITAL'
                      AND appPackageName IN (
                        'com.zhiliaoapp.musically',
                        'com.twitter.android',
                        'com.nhn.android.search',
                        'net.daum.android.map'
                      )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    UPDATE lifelog
                    SET name = CASE appPackageName
                            WHEN 'com.coupang.mobile.play' THEN 'Entertainment'
                            WHEN 'com.google.android.apps.docs.editors.sheets' THEN 'Productivity'
                            WHEN 'com.google.android.apps.docs.editors.slides' THEN 'Productivity'
                            WHEN 'com.google.android.apps.bard' THEN 'Productivity'
                            WHEN 'com.openai.chatgpt' THEN 'Productivity'
                            WHEN 'com.dooray.all' THEN 'Business'
                            WHEN 'us.zoom.videomeetings' THEN 'Business'
                            WHEN 'com.kaist.kaist_idcard' THEN 'Education'
                            WHEN 'com.samsung.android.oneconnect' THEN 'Lifestyle'
                            WHEN 'com.google.android.apps.chromecast.app' THEN 'Lifestyle'
                            WHEN 'com.dbs.kurly.m2' THEN 'Shopping'
                            WHEN 'com.nhn.android.nmap' THEN 'Maps & Navigation'
                            WHEN 'kr.co.srail.newapp' THEN 'Travel & Local'
                            WHEN 'com.korail.talk' THEN 'Travel & Local'
                            WHEN 'com.naverfin.payapp' THEN 'Finance'
                            WHEN 'com.rainist.banksalad2' THEN 'Finance'
                            WHEN 'com.samsungpop.android.mpop' THEN 'Finance'
                            WHEN 'com.sec.android.app.shealth' THEN 'Health & Fitness'
                            WHEN 'com.google.android.apps.healthdata' THEN 'Health & Fitness'
                            WHEN 'com.newchat.setlog' THEN 'Social'
                            WHEN 'com.sec.android.app.popupcalculator' THEN 'Tools'
                            WHEN 'com.sec.android.app.myfiles' THEN 'Tools'
                            WHEN 'com.google.android.apps.nbu.files' THEN 'Tools'
                            WHEN 'com.starbucks.co' THEN 'Food & Drink'
                            WHEN 'com.sampleapp' THEN 'Food & Drink'
                            WHEN 'com.towneers.www' THEN 'Social'
                            ELSE name
                        END,
                        appCategory = CASE appPackageName
                            WHEN 'com.coupang.mobile.play' THEN 'Entertainment'
                            WHEN 'com.google.android.apps.docs.editors.sheets' THEN 'Productivity'
                            WHEN 'com.google.android.apps.docs.editors.slides' THEN 'Productivity'
                            WHEN 'com.google.android.apps.bard' THEN 'Productivity'
                            WHEN 'com.openai.chatgpt' THEN 'Productivity'
                            WHEN 'com.dooray.all' THEN 'Business'
                            WHEN 'us.zoom.videomeetings' THEN 'Business'
                            WHEN 'com.kaist.kaist_idcard' THEN 'Education'
                            WHEN 'com.samsung.android.oneconnect' THEN 'Lifestyle'
                            WHEN 'com.google.android.apps.chromecast.app' THEN 'Lifestyle'
                            WHEN 'com.dbs.kurly.m2' THEN 'Shopping'
                            WHEN 'com.nhn.android.nmap' THEN 'Maps & Navigation'
                            WHEN 'kr.co.srail.newapp' THEN 'Travel & Local'
                            WHEN 'com.korail.talk' THEN 'Travel & Local'
                            WHEN 'com.naverfin.payapp' THEN 'Finance'
                            WHEN 'com.rainist.banksalad2' THEN 'Finance'
                            WHEN 'com.samsungpop.android.mpop' THEN 'Finance'
                            WHEN 'com.sec.android.app.shealth' THEN 'Health & Fitness'
                            WHEN 'com.google.android.apps.healthdata' THEN 'Health & Fitness'
                            WHEN 'com.newchat.setlog' THEN 'Social'
                            WHEN 'com.sec.android.app.popupcalculator' THEN 'Tools'
                            WHEN 'com.sec.android.app.myfiles' THEN 'Tools'
                            WHEN 'com.google.android.apps.nbu.files' THEN 'Tools'
                            WHEN 'com.starbucks.co' THEN 'Food & Drink'
                            WHEN 'com.sampleapp' THEN 'Food & Drink'
                            WHEN 'com.towneers.www' THEN 'Social'
                            ELSE appCategory
                        END
                    WHERE category = 'DIGITAL'
                      AND appPackageName IN (
                        'com.coupang.mobile.play',
                        'com.google.android.apps.docs.editors.sheets',
                        'com.google.android.apps.docs.editors.slides',
                        'com.google.android.apps.bard',
                        'com.openai.chatgpt',
                        'com.dooray.all',
                        'us.zoom.videomeetings',
                        'com.kaist.kaist_idcard',
                        'com.samsung.android.oneconnect',
                        'com.google.android.apps.chromecast.app',
                        'com.dbs.kurly.m2',
                        'com.nhn.android.nmap',
                        'kr.co.srail.newapp',
                        'com.korail.talk',
                        'com.naverfin.payapp',
                        'com.rainist.banksalad2',
                        'com.samsungpop.android.mpop',
                        'com.sec.android.app.shealth',
                        'com.google.android.apps.healthdata',
                        'com.newchat.setlog',
                        'com.sec.android.app.popupcalculator',
                        'com.sec.android.app.myfiles',
                        'com.google.android.apps.nbu.files',
                        'com.starbucks.co',
                        'com.sampleapp',
                        'com.towneers.www'
                      )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ble_scan_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        scanDurationSec INTEGER NOT NULL,
                        deviceCountTotal INTEGER NOT NULL,
                        rssiCountGeMinus50 INTEGER NOT NULL DEFAULT 0,
                        rssiCountMinus60ToMinus51 INTEGER NOT NULL DEFAULT 0,
                        rssiCountMinus70ToMinus61 INTEGER NOT NULL DEFAULT 0,
                        rssiCountMinus80ToMinus71 INTEGER NOT NULL DEFAULT 0,
                        rssiValues TEXT NOT NULL,
                        bluetoothEnabled INTEGER NOT NULL,
                        scanSuccess INTEGER NOT NULL,
                        failureReason TEXT NOT NULL,
                        isSynced INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO ble_scan_new (
                        id,
                        date,
                        timestamp,
                        scanDurationSec,
                        deviceCountTotal,
                        rssiCountGeMinus50,
                        rssiCountMinus60ToMinus51,
                        rssiCountMinus70ToMinus61,
                        rssiCountMinus80ToMinus71,
                        rssiValues,
                        bluetoothEnabled,
                        scanSuccess,
                        failureReason,
                        isSynced
                    )
                    SELECT
                        id,
                        date,
                        timestamp,
                        scanDurationSec,
                        deviceCountTotal,
                        rssiCountGeMinus50,
                        rssiCountMinus60ToMinus51,
                        rssiCountMinus70ToMinus61,
                        rssiCountMinus80ToMinus71,
                        rssiValues,
                        bluetoothEnabled,
                        scanSuccess,
                        failureReason,
                        isSynced
                    FROM ble_scan
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE ble_scan")
                db.execSQL("ALTER TABLE ble_scan_new RENAME TO ble_scan")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lifelog ADD COLUMN researchPrimaryCategory TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE lifelog ADD COLUMN secondaryTags TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    UPDATE lifelog
                    SET researchPrimaryCategory = CASE
                            WHEN category = 'DIGITAL' THEN 'Other'
                            ELSE ''
                        END,
                        secondaryTags = CASE
                            WHEN category = 'DIGITAL' THEN 'unknown'
                            ELSE ''
                        END,
                        rawName = '',
                        appPackageName = ''
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    DELETE FROM lifelog
                    WHERE id NOT IN (
                        SELECT MIN(id)
                        FROM lifelog
                        GROUP BY
                            category,
                            name,
                            researchPrimaryCategory,
                            secondaryTags,
                            socialDirection,
                            startTime,
                            endTime
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS index_lifelog_category_name_researchPrimaryCategory_secondaryTags_socialDirection_startTime_endTime
                    ON lifelog(
                        category,
                        name,
                        researchPrimaryCategory,
                        secondaryTags,
                        socialDirection,
                        startTime,
                        endTime
                    )
                    """.trimIndent()
                )
            }
        }

        fun getDatabase(context: Context): LifelogDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    LifelogDatabase::class.java,
                    "lifelog_db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

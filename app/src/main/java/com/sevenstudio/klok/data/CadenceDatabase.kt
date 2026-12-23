package com.sevenstudio.klok.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AlarmGroupEntity::class,
        AlarmEntity::class,
        AppSettingsEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
abstract class CadenceDatabase : RoomDatabase() {
    abstract fun alarmGroupDao(): AlarmGroupDao
    abstract fun alarmDao(): AlarmDao
    abstract fun appSettingsDao(): AppSettingsDao

    companion object {
        const val DATABASE_NAME = "klok_alarms.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN progressiveVolumeEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN progressiveStartPercent INTEGER NOT NULL DEFAULT 20")
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN progressiveMaxPercent INTEGER NOT NULL DEFAULT 90")
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN spokenTimeEnabled INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE alarms ADD COLUMN progressiveVolumeEnabledOverride INTEGER")
                db.execSQL("ALTER TABLE alarms ADD COLUMN progressiveStartPercentOverride INTEGER")
                db.execSQL("ALTER TABLE alarms ADD COLUMN progressiveMaxPercentOverride INTEGER")
                db.execSQL("ALTER TABLE alarms ADD COLUMN spokenTimeOverride INTEGER")
                db.execSQL("ALTER TABLE alarms ADD COLUMN deleteAfterRing INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE app_settings ADD COLUMN volumeButtonActionName TEXT NOT NULL DEFAULT 'SNOOZE'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN flipToSnoozeEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN dismissMethodName TEXT NOT NULL DEFAULT 'SLIDE'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN awakeSkipRequiresHold INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN preAlarmNotificationMinutes INTEGER NOT NULL DEFAULT 30")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN spokenTimeEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN autoUpdateCheckEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN githubRepo TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN lastUpdateCheckEpochMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN dismissedUpdateVersion TEXT")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN customEmoji TEXT")
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN vibrationPattern TEXT NOT NULL DEFAULT 'STANDARD'")
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN sunriseMinutes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN skipPublicHolidays INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN isStandalone INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE alarms ADD COLUMN vibrationPatternOverride TEXT")

                db.execSQL("ALTER TABLE app_settings ADD COLUMN defaultSunriseMinutes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN holidayCountryCode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN defaultVibrationPattern TEXT NOT NULL DEFAULT 'STANDARD'")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN wakeUpCheckMinutesOverride INTEGER")
                db.execSQL("ALTER TABLE alarm_groups ADD COLUMN decreasingSnoozeEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE alarms ADD COLUMN decreasingSnoozeOverride INTEGER")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN wakeUpCheckMinutes INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_settings ADD COLUMN showNextAlarmNotification INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weatherBackdropEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weatherCityName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weatherLatitude REAL")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weatherLongitude REAL")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weatherProvider TEXT NOT NULL DEFAULT 'OPEN_METEO'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weatherUseCurrentLocation INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_settings ADD COLUMN goodnightCheckEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN eveningHour INTEGER NOT NULL DEFAULT 21")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN faceDownMode TEXT NOT NULL DEFAULT 'OFF'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weatherEarlyMinutes INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun build(context: Context): CadenceDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                CadenceDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                )
                .build()
    }
}

package com.sevenstudio.klok.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherProvider
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class CadenceDatabaseMigrationTest {

    private lateinit var context: Context
    private val dbFilesToClean = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        for (name in dbFilesToClean) {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migration1To2To3_preservesAllUserRowsAndPassesRoomSchemaValidation() = runTest {
        val dbName = "klok_migration_v1_v3_test.db"
        dbFilesToClean.add(dbName)
        context.deleteDatabase(dbName)

        // Seed a genuine v1 SQLite database using the exact schema from schemas/.../1.json.
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarm_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `colorName` TEXT NOT NULL, `iconName` TEXT NOT NULL, " +
                    "`isEnabled` INTEGER NOT NULL, `defaultScheduleBitmask` INTEGER NOT NULL, " +
                    "`defaultSnoozeMinutes` INTEGER NOT NULL, `defaultMaxSnoozeCount` INTEGER NOT NULL, " +
                    "`defaultCrescendoSeconds` INTEGER NOT NULL, `defaultVibrate` INTEGER NOT NULL, " +
                    "`defaultSoundUri` TEXT, `defaultMinVolumePercent` INTEGER NOT NULL, " +
                    "`skippedUntilEpochMillis` INTEGER, `sortOrder` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`group_id` INTEGER NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, " +
                    "`label` TEXT NOT NULL, `isEnabled` INTEGER NOT NULL, `scheduleOverrideBitmask` INTEGER, " +
                    "`soundUriOverride` TEXT, `vibrateOverride` INTEGER, `snoozeMinutesOverride` INTEGER, " +
                    "`maxSnoozeCountOverride` INTEGER, `crescendoSecondsOverride` INTEGER, " +
                    "`skippedUntilEpochMillis` INTEGER, `snoozedUntilEpochMillis` INTEGER, " +
                    "`currentSnoozeCount` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`group_id`) REFERENCES `alarm_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_alarms_group_id` ON `alarms` (`group_id`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `themeModeName` TEXT NOT NULL, " +
                    "`useDynamicColor` INTEGER NOT NULL, `use24HourFormat` INTEGER, " +
                    "`alarmVolumeFloorEnabled` INTEGER NOT NULL, `alarmVolumeFloorPercent` INTEGER NOT NULL, " +
                    "`autoSilenceMinutes` INTEGER NOT NULL, `dismissRequiresSlide` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES(42, '52a03d8c784f5d031ff0dc41bd1e46a8')")

            db.execSQL(
                "INSERT INTO alarm_groups (id, name, colorName, iconName, isEnabled, defaultScheduleBitmask, " +
                    "defaultSnoozeMinutes, defaultMaxSnoozeCount, defaultCrescendoSeconds, defaultVibrate, " +
                    "defaultSoundUri, defaultMinVolumePercent, skippedUntilEpochMillis, sortOrder, createdAtEpochMillis) " +
                    "VALUES (1, 'Morning', 'INDIGO', 'SUNRISE', 1, 31, 9, 3, 30, 1, NULL, 70, NULL, 0, 1000)",
            )
            db.execSQL(
                "INSERT INTO alarms (id, group_id, hour, minute, label, isEnabled, scheduleOverrideBitmask, " +
                    "soundUriOverride, vibrateOverride, snoozeMinutesOverride, maxSnoozeCountOverride, " +
                    "crescendoSecondsOverride, skippedUntilEpochMillis, snoozedUntilEpochMillis, " +
                    "currentSnoozeCount, createdAtEpochMillis) " +
                    "VALUES (10, 1, 7, 23, 'Wake up', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0, 1001)",
            )
            db.execSQL(
                "INSERT INTO app_settings (id, themeModeName, useDynamicColor, use24HourFormat, " +
                    "alarmVolumeFloorEnabled, alarmVolumeFloorPercent, autoSilenceMinutes, dismissRequiresSlide) " +
                    "VALUES (1, 'DARK', 1, 1, 1, 80, 12, 0)",
            )
            db.version = 1
        }

        // Open with Room v6 and explicit migrations ONLY (no destructive fallback!).
        val migratedDb = Room.databaseBuilder(context, CadenceDatabase::class.java, dbName)
            .addMigrations(
                CadenceDatabase.MIGRATION_1_2,
                CadenceDatabase.MIGRATION_2_3,
                CadenceDatabase.MIGRATION_3_4,
                CadenceDatabase.MIGRATION_4_5,
                CadenceDatabase.MIGRATION_5_6,
                CadenceDatabase.MIGRATION_6_7,
            )
            .allowMainThreadQueries()
            .build()

        try {
            val groups = migratedDb.alarmGroupDao().getAllGroupsWithAlarms()
            assertEquals(1, groups.size)
            val group = groups.single().group.toDomain()
            assertEquals("Morning", group.name)
            assertNull(group.customEmoji)
            assertEquals(VibrationPattern.STANDARD, group.vibrationPattern)
            assertEquals(0, group.sunriseMinutes)
            assertFalse(group.skipPublicHolidays)
            assertFalse(group.isStandalone)
            assertNull(group.wakeUpCheckMinutesOverride)
            assertFalse(group.decreasingSnoozeEnabled)
            assertTrue(group.progressiveVolumeEnabled)
            assertEquals(20, group.progressiveStartPercent)
            assertEquals(90, group.progressiveMaxPercent)

            val alarm = groups.single().alarms.single().toDomain()
            assertEquals(7, alarm.hour)
            assertEquals(23, alarm.minute)
            assertEquals("Wake up", alarm.label)
            assertNull(alarm.vibrationPatternOverride)
            assertNull(alarm.decreasingSnoozeOverride)
            assertFalse(alarm.deleteAfterRing)

            val settings = migratedDb.appSettingsDao().getSettings()!!.toDomain()
            assertEquals(80, settings.alarmVolumeFloorPercent)
            assertEquals(12, settings.autoSilenceMinutes)
            assertEquals(0, settings.defaultSunriseMinutes)
            assertEquals("", settings.holidayCountryCode)
            assertEquals(VibrationPattern.STANDARD, settings.defaultVibrationPattern)
            assertEquals(0, settings.wakeUpCheckMinutes)
            assertTrue(settings.showNextAlarmNotification)
            assertFalse(settings.weatherBackdropEnabled)
            assertEquals("", settings.weatherCityName)
            assertNull(settings.weatherLatitude)
            assertNull(settings.weatherLongitude)
            assertEquals(WeatherProvider.OPEN_METEO, settings.weatherProvider)
            assertFalse(settings.weatherUseCurrentLocation)
            assertTrue(settings.autoUpdateCheckEnabled)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration2To3_preservesExistingV2RowsAndAddsPhase5Defaults() = runTest {
        val dbName = "klok_migration_v2_v3_test.db"
        dbFilesToClean.add(dbName)
        context.deleteDatabase(dbName)

        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarm_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `colorName` TEXT NOT NULL, `iconName` TEXT NOT NULL, " +
                    "`isEnabled` INTEGER NOT NULL, `defaultScheduleBitmask` INTEGER NOT NULL, " +
                    "`defaultSnoozeMinutes` INTEGER NOT NULL, `defaultMaxSnoozeCount` INTEGER NOT NULL, " +
                    "`defaultCrescendoSeconds` INTEGER NOT NULL, `defaultVibrate` INTEGER NOT NULL, " +
                    "`defaultSoundUri` TEXT, `defaultMinVolumePercent` INTEGER NOT NULL, " +
                    "`progressiveVolumeEnabled` INTEGER NOT NULL, `progressiveStartPercent` INTEGER NOT NULL, " +
                    "`progressiveMaxPercent` INTEGER NOT NULL, `spokenTimeEnabled` INTEGER NOT NULL, " +
                    "`skippedUntilEpochMillis` INTEGER, `sortOrder` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`group_id` INTEGER NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, " +
                    "`label` TEXT NOT NULL, `isEnabled` INTEGER NOT NULL, `scheduleOverrideBitmask` INTEGER, " +
                    "`soundUriOverride` TEXT, `vibrateOverride` INTEGER, `snoozeMinutesOverride` INTEGER, " +
                    "`maxSnoozeCountOverride` INTEGER, `crescendoSecondsOverride` INTEGER, " +
                    "`progressiveVolumeEnabledOverride` INTEGER, `progressiveStartPercentOverride` INTEGER, " +
                    "`progressiveMaxPercentOverride` INTEGER, `spokenTimeOverride` INTEGER, " +
                    "`deleteAfterRing` INTEGER NOT NULL, `skippedUntilEpochMillis` INTEGER, " +
                    "`snoozedUntilEpochMillis` INTEGER, `currentSnoozeCount` INTEGER NOT NULL, " +
                    "`createdAtEpochMillis` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`group_id`) REFERENCES `alarm_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_alarms_group_id` ON `alarms` (`group_id`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `themeModeName` TEXT NOT NULL, " +
                    "`useDynamicColor` INTEGER NOT NULL, `use24HourFormat` INTEGER, " +
                    "`alarmVolumeFloorEnabled` INTEGER NOT NULL, `alarmVolumeFloorPercent` INTEGER NOT NULL, " +
                    "`autoSilenceMinutes` INTEGER NOT NULL, `dismissRequiresSlide` INTEGER NOT NULL, " +
                    "`volumeButtonActionName` TEXT NOT NULL, `flipToSnoozeEnabled` INTEGER NOT NULL, " +
                    "`dismissMethodName` TEXT NOT NULL, `awakeSkipRequiresHold` INTEGER NOT NULL, " +
                    "`preAlarmNotificationMinutes` INTEGER NOT NULL, `spokenTimeEnabled` INTEGER NOT NULL, " +
                    "`autoUpdateCheckEnabled` INTEGER NOT NULL, `githubRepo` TEXT NOT NULL, " +
                    "`lastUpdateCheckEpochMillis` INTEGER NOT NULL, `dismissedUpdateVersion` TEXT, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES(42, '33f01471709affc2eb406d4e54da4ea8')")

            db.execSQL(
                "INSERT INTO alarm_groups VALUES (2, 'Gym', 'SAGE', 'GYM', 1, 31, 5, 2, 20, 1, NULL, 75, 1, 25, 85, 1, NULL, 1, 2000)",
            )
            db.execSQL(
                "INSERT INTO alarms VALUES (20, 2, 6, 15, 'Cardio', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0, NULL, NULL, 0, 2001)",
            )
            db.execSQL(
                "INSERT INTO app_settings VALUES (1, 'SYSTEM', 1, NULL, 1, 70, 15, 0, 'SNOOZE', 1, 'SLIDE', 1, 30, 1, 1, '7sStudio/klok', 999, NULL)",
            )
            db.version = 2
        }

        val migratedDb = Room.databaseBuilder(context, CadenceDatabase::class.java, dbName)
            .addMigrations(
                CadenceDatabase.MIGRATION_1_2,
                CadenceDatabase.MIGRATION_2_3,
                CadenceDatabase.MIGRATION_3_4,
                CadenceDatabase.MIGRATION_4_5,
                CadenceDatabase.MIGRATION_5_6,
                CadenceDatabase.MIGRATION_6_7,
            )
            .allowMainThreadQueries()
            .build()

        try {
            val groupWithAlarms = migratedDb.alarmGroupDao().getGroupWithAlarms(2L)!!
            assertEquals("Gym", groupWithAlarms.group.name)
            assertNull(groupWithAlarms.group.customEmoji)
            assertEquals(VibrationPattern.STANDARD, groupWithAlarms.group.toDomain().vibrationPattern)
            assertEquals(0, groupWithAlarms.group.sunriseMinutes)
            assertFalse(groupWithAlarms.group.skipPublicHolidays)
            assertFalse(groupWithAlarms.group.isStandalone)
            assertNull(groupWithAlarms.group.wakeUpCheckMinutesOverride)
            assertFalse(groupWithAlarms.group.decreasingSnoozeEnabled)
            assertEquals("Cardio", groupWithAlarms.alarms.single().label)
            assertNull(groupWithAlarms.alarms.single().vibrationPatternOverride)
            assertNull(groupWithAlarms.alarms.single().decreasingSnoozeOverride)

            val settings = migratedDb.appSettingsDao().getSettings()!!.toDomain()
            assertEquals("7sStudio/klok", settings.githubRepo)
            assertEquals(0, settings.defaultSunriseMinutes)
            assertEquals("", settings.holidayCountryCode)
            assertEquals(VibrationPattern.STANDARD, settings.defaultVibrationPattern)
            assertEquals(0, settings.wakeUpCheckMinutes)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration3To4_preservesV3RowsAndAddsWakeUpCheckAndDecreasingSnooze() = runTest {
        val dbName = "klok_migration_v3_v4_test.db"
        dbFilesToClean.add(dbName)
        context.deleteDatabase(dbName)

        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarm_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `colorName` TEXT NOT NULL, `iconName` TEXT NOT NULL, " +
                    "`customEmoji` TEXT, `isEnabled` INTEGER NOT NULL, `defaultScheduleBitmask` INTEGER NOT NULL, " +
                    "`defaultSnoozeMinutes` INTEGER NOT NULL, `defaultMaxSnoozeCount` INTEGER NOT NULL, " +
                    "`defaultCrescendoSeconds` INTEGER NOT NULL, `defaultVibrate` INTEGER NOT NULL, " +
                    "`vibrationPattern` TEXT NOT NULL, `defaultSoundUri` TEXT, `defaultMinVolumePercent` INTEGER NOT NULL, " +
                    "`progressiveVolumeEnabled` INTEGER NOT NULL, `progressiveStartPercent` INTEGER NOT NULL, " +
                    "`progressiveMaxPercent` INTEGER NOT NULL, `spokenTimeEnabled` INTEGER NOT NULL, " +
                    "`sunriseMinutes` INTEGER NOT NULL, `skipPublicHolidays` INTEGER NOT NULL, " +
                    "`isStandalone` INTEGER NOT NULL, `skippedUntilEpochMillis` INTEGER, " +
                    "`sortOrder` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`group_id` INTEGER NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, " +
                    "`label` TEXT NOT NULL, `isEnabled` INTEGER NOT NULL, `scheduleOverrideBitmask` INTEGER, " +
                    "`soundUriOverride` TEXT, `vibrateOverride` INTEGER, `vibrationPatternOverride` TEXT, " +
                    "`snoozeMinutesOverride` INTEGER, `maxSnoozeCountOverride` INTEGER, " +
                    "`crescendoSecondsOverride` INTEGER, `progressiveVolumeEnabledOverride` INTEGER, " +
                    "`progressiveStartPercentOverride` INTEGER, `progressiveMaxPercentOverride` INTEGER, " +
                    "`spokenTimeOverride` INTEGER, `deleteAfterRing` INTEGER NOT NULL, " +
                    "`skippedUntilEpochMillis` INTEGER, `snoozedUntilEpochMillis` INTEGER, " +
                    "`currentSnoozeCount` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`group_id`) REFERENCES `alarm_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_alarms_group_id` ON `alarms` (`group_id`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `themeModeName` TEXT NOT NULL, " +
                    "`useDynamicColor` INTEGER NOT NULL, `use24HourFormat` INTEGER, " +
                    "`alarmVolumeFloorEnabled` INTEGER NOT NULL, `alarmVolumeFloorPercent` INTEGER NOT NULL, " +
                    "`autoSilenceMinutes` INTEGER NOT NULL, `dismissRequiresSlide` INTEGER NOT NULL, " +
                    "`volumeButtonActionName` TEXT NOT NULL, `flipToSnoozeEnabled` INTEGER NOT NULL, " +
                    "`dismissMethodName` TEXT NOT NULL, `awakeSkipRequiresHold` INTEGER NOT NULL, " +
                    "`preAlarmNotificationMinutes` INTEGER NOT NULL, `spokenTimeEnabled` INTEGER NOT NULL, " +
                    "`defaultSunriseMinutes` INTEGER NOT NULL, `holidayCountryCode` TEXT NOT NULL, " +
                    "`defaultVibrationPattern` TEXT NOT NULL, `autoUpdateCheckEnabled` INTEGER NOT NULL, " +
                    "`githubRepo` TEXT NOT NULL, `lastUpdateCheckEpochMillis` INTEGER NOT NULL, " +
                    "`dismissedUpdateVersion` TEXT, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "INSERT INTO alarm_groups VALUES (3, 'Work', 'INDIGO', 'WORK', NULL, 1, 31, 9, 3, 30, 1, " +
                    "'HEARTBEAT', NULL, 70, 1, 20, 90, 0, 3, 1, 0, NULL, 0, 3000)",
            )
            db.execSQL(
                "INSERT INTO alarms VALUES (30, 3, 7, 0, 'Standup', 1, NULL, NULL, NULL, 'STRONG', NULL, NULL, " +
                    "NULL, NULL, NULL, NULL, NULL, 0, NULL, NULL, 0, 3001)",
            )
            db.execSQL(
                "INSERT INTO app_settings VALUES (1, 'DARK', 1, 1, 1, 75, 15, 0, 'SNOOZE', 1, 'SLIDE', 1, 30, 0, " +
                    "3, 'FR', 'HEARTBEAT', 1, '7sStudio/klok', 5000, NULL)",
            )
            db.version = 3
        }

        val migratedDb = Room.databaseBuilder(context, CadenceDatabase::class.java, dbName)
            .addMigrations(
                CadenceDatabase.MIGRATION_1_2,
                CadenceDatabase.MIGRATION_2_3,
                CadenceDatabase.MIGRATION_3_4,
                CadenceDatabase.MIGRATION_4_5,
                CadenceDatabase.MIGRATION_5_6,
                CadenceDatabase.MIGRATION_6_7,
            )
            .allowMainThreadQueries()
            .build()

        try {
            val gwa = migratedDb.alarmGroupDao().getGroupWithAlarms(3L)!!
            assertEquals("Work", gwa.group.name)
            assertEquals(VibrationPattern.HEARTBEAT, gwa.group.toDomain().vibrationPattern)
            assertNull(gwa.group.wakeUpCheckMinutesOverride)
            assertFalse(gwa.group.decreasingSnoozeEnabled)

            val alarm = gwa.alarms.single().toDomain()
            assertEquals(VibrationPattern.STRONG, alarm.vibrationPatternOverride)
            assertNull(alarm.decreasingSnoozeOverride)

            val settings = migratedDb.appSettingsDao().getSettings()!!.toDomain()
            assertEquals("FR", settings.holidayCountryCode)
            assertEquals(0, settings.wakeUpCheckMinutes)
            assertTrue(settings.showNextAlarmNotification)
            assertFalse(settings.weatherBackdropEnabled)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration4To5_preservesV4RowsAndAddsNextAlarmAndWeatherSettings() = runTest {
        val dbName = "klok_migration_v4_v5_test.db"
        dbFilesToClean.add(dbName)
        context.deleteDatabase(dbName)

        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarm_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `colorName` TEXT NOT NULL, `iconName` TEXT NOT NULL, " +
                    "`customEmoji` TEXT, `isEnabled` INTEGER NOT NULL, `defaultScheduleBitmask` INTEGER NOT NULL, " +
                    "`defaultSnoozeMinutes` INTEGER NOT NULL, `defaultMaxSnoozeCount` INTEGER NOT NULL, " +
                    "`defaultCrescendoSeconds` INTEGER NOT NULL, `defaultVibrate` INTEGER NOT NULL, " +
                    "`vibrationPattern` TEXT NOT NULL, `defaultSoundUri` TEXT, `defaultMinVolumePercent` INTEGER NOT NULL, " +
                    "`progressiveVolumeEnabled` INTEGER NOT NULL, `progressiveStartPercent` INTEGER NOT NULL, " +
                    "`progressiveMaxPercent` INTEGER NOT NULL, `spokenTimeEnabled` INTEGER NOT NULL, " +
                    "`sunriseMinutes` INTEGER NOT NULL, `skipPublicHolidays` INTEGER NOT NULL, " +
                    "`isStandalone` INTEGER NOT NULL, `wakeUpCheckMinutesOverride` INTEGER, " +
                    "`decreasingSnoozeEnabled` INTEGER NOT NULL, `skippedUntilEpochMillis` INTEGER, " +
                    "`sortOrder` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`group_id` INTEGER NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, " +
                    "`label` TEXT NOT NULL, `isEnabled` INTEGER NOT NULL, `scheduleOverrideBitmask` INTEGER, " +
                    "`soundUriOverride` TEXT, `vibrateOverride` INTEGER, `vibrationPatternOverride` TEXT, " +
                    "`snoozeMinutesOverride` INTEGER, `maxSnoozeCountOverride` INTEGER, " +
                    "`crescendoSecondsOverride` INTEGER, `progressiveVolumeEnabledOverride` INTEGER, " +
                    "`progressiveStartPercentOverride` INTEGER, `progressiveMaxPercentOverride` INTEGER, " +
                    "`spokenTimeOverride` INTEGER, `decreasingSnoozeOverride` INTEGER, `deleteAfterRing` INTEGER NOT NULL, " +
                    "`skippedUntilEpochMillis` INTEGER, `snoozedUntilEpochMillis` INTEGER, " +
                    "`currentSnoozeCount` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`group_id`) REFERENCES `alarm_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_alarms_group_id` ON `alarms` (`group_id`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `themeModeName` TEXT NOT NULL, " +
                    "`useDynamicColor` INTEGER NOT NULL, `use24HourFormat` INTEGER, " +
                    "`alarmVolumeFloorEnabled` INTEGER NOT NULL, `alarmVolumeFloorPercent` INTEGER NOT NULL, " +
                    "`autoSilenceMinutes` INTEGER NOT NULL, `dismissRequiresSlide` INTEGER NOT NULL, " +
                    "`volumeButtonActionName` TEXT NOT NULL, `flipToSnoozeEnabled` INTEGER NOT NULL, " +
                    "`dismissMethodName` TEXT NOT NULL, `awakeSkipRequiresHold` INTEGER NOT NULL, " +
                    "`preAlarmNotificationMinutes` INTEGER NOT NULL, `spokenTimeEnabled` INTEGER NOT NULL, " +
                    "`defaultSunriseMinutes` INTEGER NOT NULL, `holidayCountryCode` TEXT NOT NULL, " +
                    "`defaultVibrationPattern` TEXT NOT NULL, `wakeUpCheckMinutes` INTEGER NOT NULL, " +
                    "`autoUpdateCheckEnabled` INTEGER NOT NULL, `githubRepo` TEXT NOT NULL, " +
                    "`lastUpdateCheckEpochMillis` INTEGER NOT NULL, `dismissedUpdateVersion` TEXT, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "INSERT INTO app_settings VALUES (1, 'DARK', 1, 1, 1, 75, 15, 0, 'SNOOZE', 1, 'SLIDE', 1, 30, 0, " +
                    "3, 'DZ', 'HEARTBEAT', 5, 1, '7sStudio/klok', 7000, NULL)",
            )
            db.version = 4
        }

        val migratedDb = Room.databaseBuilder(context, CadenceDatabase::class.java, dbName)
            .addMigrations(
                CadenceDatabase.MIGRATION_1_2,
                CadenceDatabase.MIGRATION_2_3,
                CadenceDatabase.MIGRATION_3_4,
                CadenceDatabase.MIGRATION_4_5,
                CadenceDatabase.MIGRATION_5_6,
                CadenceDatabase.MIGRATION_6_7,
            )
            .allowMainThreadQueries()
            .build()

        try {
            val settings = migratedDb.appSettingsDao().getSettings()!!.toDomain()
            assertEquals("DZ", settings.holidayCountryCode)
            assertEquals(5, settings.wakeUpCheckMinutes)
            assertTrue(settings.showNextAlarmNotification)
            assertFalse(settings.weatherBackdropEnabled)
            assertEquals("", settings.weatherCityName)
            assertNull(settings.weatherLatitude)
            assertNull(settings.weatherLongitude)
            assertEquals(WeatherProvider.OPEN_METEO, settings.weatherProvider)
            assertFalse(settings.weatherUseCurrentLocation)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration5To6_preservesV5RowsAndAddsWeatherProviderAndCurrentLocation() = runTest {
        val dbName = "klok_migration_v5_v6_test.db"
        dbFilesToClean.add(dbName)
        context.deleteDatabase(dbName)

        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarm_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `colorName` TEXT NOT NULL, `iconName` TEXT NOT NULL, " +
                    "`customEmoji` TEXT, `isEnabled` INTEGER NOT NULL, `defaultScheduleBitmask` INTEGER NOT NULL, " +
                    "`defaultSnoozeMinutes` INTEGER NOT NULL, `defaultMaxSnoozeCount` INTEGER NOT NULL, " +
                    "`defaultCrescendoSeconds` INTEGER NOT NULL, `defaultVibrate` INTEGER NOT NULL, " +
                    "`vibrationPattern` TEXT NOT NULL, `defaultSoundUri` TEXT, `defaultMinVolumePercent` INTEGER NOT NULL, " +
                    "`progressiveVolumeEnabled` INTEGER NOT NULL, `progressiveStartPercent` INTEGER NOT NULL, " +
                    "`progressiveMaxPercent` INTEGER NOT NULL, `spokenTimeEnabled` INTEGER NOT NULL, " +
                    "`sunriseMinutes` INTEGER NOT NULL, `skipPublicHolidays` INTEGER NOT NULL, " +
                    "`isStandalone` INTEGER NOT NULL, `wakeUpCheckMinutesOverride` INTEGER, " +
                    "`decreasingSnoozeEnabled` INTEGER NOT NULL, `skippedUntilEpochMillis` INTEGER, " +
                    "`sortOrder` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`group_id` INTEGER NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, " +
                    "`label` TEXT NOT NULL, `isEnabled` INTEGER NOT NULL, `scheduleOverrideBitmask` INTEGER, " +
                    "`soundUriOverride` TEXT, `vibrateOverride` INTEGER, `vibrationPatternOverride` TEXT, " +
                    "`snoozeMinutesOverride` INTEGER, `maxSnoozeCountOverride` INTEGER, " +
                    "`crescendoSecondsOverride` INTEGER, `progressiveVolumeEnabledOverride` INTEGER, " +
                    "`progressiveStartPercentOverride` INTEGER, `progressiveMaxPercentOverride` INTEGER, " +
                    "`spokenTimeOverride` INTEGER, `decreasingSnoozeOverride` INTEGER, `deleteAfterRing` INTEGER NOT NULL, " +
                    "`skippedUntilEpochMillis` INTEGER, `snoozedUntilEpochMillis` INTEGER, " +
                    "`currentSnoozeCount` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`group_id`) REFERENCES `alarm_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_alarms_group_id` ON `alarms` (`group_id`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `themeModeName` TEXT NOT NULL, " +
                    "`useDynamicColor` INTEGER NOT NULL, `use24HourFormat` INTEGER, " +
                    "`alarmVolumeFloorEnabled` INTEGER NOT NULL, `alarmVolumeFloorPercent` INTEGER NOT NULL, " +
                    "`autoSilenceMinutes` INTEGER NOT NULL, `dismissRequiresSlide` INTEGER NOT NULL, " +
                    "`volumeButtonActionName` TEXT NOT NULL, `flipToSnoozeEnabled` INTEGER NOT NULL, " +
                    "`dismissMethodName` TEXT NOT NULL, `awakeSkipRequiresHold` INTEGER NOT NULL, " +
                    "`preAlarmNotificationMinutes` INTEGER NOT NULL, `spokenTimeEnabled` INTEGER NOT NULL, " +
                    "`defaultSunriseMinutes` INTEGER NOT NULL, `holidayCountryCode` TEXT NOT NULL, " +
                    "`defaultVibrationPattern` TEXT NOT NULL, `wakeUpCheckMinutes` INTEGER NOT NULL, " +
                    "`showNextAlarmNotification` INTEGER NOT NULL, `weatherBackdropEnabled` INTEGER NOT NULL, " +
                    "`weatherCityName` TEXT NOT NULL, `weatherLatitude` REAL, `weatherLongitude` REAL, " +
                    "`autoUpdateCheckEnabled` INTEGER NOT NULL, `githubRepo` TEXT NOT NULL, " +
                    "`lastUpdateCheckEpochMillis` INTEGER NOT NULL, `dismissedUpdateVersion` TEXT, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "INSERT INTO app_settings VALUES (1, 'SYSTEM', 1, 1, 1, 70, 15, 0, 'SNOOZE', 1, 'SLIDE', 1, 30, 0, " +
                    "3, 'FR', 'STANDARD', 5, 1, 1, 'Paris', 48.8566, 2.3522, 1, '7sStudio/klok', 9000, NULL)",
            )
            db.version = 5
        }

        val migratedDb = Room.databaseBuilder(context, CadenceDatabase::class.java, dbName)
            .addMigrations(
                CadenceDatabase.MIGRATION_1_2,
                CadenceDatabase.MIGRATION_2_3,
                CadenceDatabase.MIGRATION_3_4,
                CadenceDatabase.MIGRATION_4_5,
                CadenceDatabase.MIGRATION_5_6,
                CadenceDatabase.MIGRATION_6_7,
            )
            .allowMainThreadQueries()
            .build()

        try {
            val settings = migratedDb.appSettingsDao().getSettings()!!.toDomain()
            assertEquals("Paris", settings.weatherCityName)
            assertEquals(48.8566, settings.weatherLatitude!!, 0.0001)
            assertEquals(2.3522, settings.weatherLongitude!!, 0.0001)
            assertTrue(settings.weatherBackdropEnabled)
            assertEquals(WeatherProvider.OPEN_METEO, settings.weatherProvider)
            assertFalse(settings.weatherUseCurrentLocation)
        } finally {
            migratedDb.close()
        }
    }

    /** Builds a version 6 database from its exported schema, exactly as 1.5.1 left it on phones. */
    @Test
    fun migration6To7_keepsSettingsAndAddsTheNight() = runTest {
        val dbName = "migration-6-7.db"
        context.deleteDatabase(dbName)
        val schema = org.json.JSONObject(java.io.File("schemas/com.sevenstudio.klok.data.CadenceDatabase/6.json").readText()).getJSONObject("database")
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices")
                for (k in 0 until (indices?.length() ?: 0)) {
                    db.execSQL(indices!!.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", table))
                }
                if (table == "app_settings") {
                    val fields = entity.getJSONArray("fields")
                    val columns = (0 until fields.length()).map { fields.getJSONObject(it) }.filter { it.optBoolean("notNull", false) }
                    val values = columns.joinToString { field ->
                        when (field.getString("columnName")) {
                            "id" -> "1"
                            "weatherCityName" -> "'Oslo'"
                            "wakeUpCheckMinutes" -> "5"
                            else -> if (field.getString("affinity") == "TEXT") "''" else "1"
                        }
                    }
                    db.execSQL("INSERT INTO app_settings (${columns.joinToString { it.getString("columnName") }}) VALUES ($values)")
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.version = 6
        }

        val migrated = Room.databaseBuilder(context, CadenceDatabase::class.java, dbName)
            .addMigrations(CadenceDatabase.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()
        try {
            val settings = migrated.appSettingsDao().getSettings()!!.toDomain()
            assertEquals("Oslo", settings.weatherCityName)
            assertEquals(5, settings.wakeUpCheckMinutes)
            assertTrue(settings.goodnightCheckEnabled)
            assertEquals(21, settings.eveningHour)
            assertEquals(com.sevenstudio.klok.model.FaceDownMode.OFF, settings.faceDownMode)
            assertEquals(0, settings.weatherEarlyMinutes)
        } finally {
            migrated.close()
        }
    }

    @Test
    fun directBootAlarmStore_roundTripsPhase5VibrationSunriseAndHolidayFields() {
        val store = DirectBootAlarmStore(context)
        val payload = AlarmTriggerPayload(
            alarmId = 707L,
            groupId = 3L,
            groupName = "Dawn",
            groupCustomEmoji = "A",
            scheduledHour = 6,
            scheduledMinute = 30,
            triggerEpochMillis = 9_000_000L,
            vibrationPattern = VibrationPattern.HEARTBEAT,
            sunriseMinutes = 5,
            wakeUpCheckMinutes = 5,
            isWakeUpCheckReRing = true,
            decreasingSnoozeEnabled = true,
        )
        store.saveSnapshot(payload)
        val restoredPayload = store.getAllSnapshots().single { it.alarmId == 707L }
        assertEquals("A", restoredPayload.groupCustomEmoji)
        assertEquals(VibrationPattern.HEARTBEAT, restoredPayload.vibrationPattern)
        assertEquals(5, restoredPayload.sunriseMinutes)
        assertEquals(5, restoredPayload.wakeUpCheckMinutes)
        assertTrue(restoredPayload.isWakeUpCheckReRing)
        assertTrue(restoredPayload.decreasingSnoozeEnabled)

        store.saveRingingSettings(
            AppSettings(
                defaultSunriseMinutes = 3,
                holidayCountryCode = "FR",
                defaultVibrationPattern = VibrationPattern.GENTLE,
                wakeUpCheckMinutes = 10,
                showNextAlarmNotification = false,
                weatherBackdropEnabled = true,
                weatherProvider = WeatherProvider.METEO_FRANCE,
                weatherUseCurrentLocation = true,
            ),
        )
        val mirrored = store.getRingingSettings()
        assertEquals(3, mirrored.defaultSunriseMinutes)
        assertEquals("FR", mirrored.holidayCountryCode)
        assertEquals(VibrationPattern.GENTLE, mirrored.defaultVibrationPattern)
        assertEquals(10, mirrored.wakeUpCheckMinutes)
        assertFalse(mirrored.showNextAlarmNotification)
        assertTrue(mirrored.weatherBackdropEnabled)
        assertEquals(WeatherProvider.METEO_FRANCE, mirrored.weatherProvider)
        assertTrue(mirrored.weatherUseCurrentLocation)

        val weather = WeatherSnapshot(
            cityName = "Algiers",
            temperatureCelsius = 19.5,
            condition = WeatherCondition.CLEAR,
            isDay = true,
            fetchedAtEpochMillis = 55_000L,
        )
        store.saveWeatherSnapshot(weather)
        assertEquals(weather, store.getWeatherSnapshot())
        store.saveWeatherSnapshot(null)
        assertNull(store.getWeatherSnapshot())
    }
}

package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import com.xingheyuzhuan.shiguangschedule.data.model.AppSettingsModel
import com.xingheyuzhuan.shiguangschedule.data.model.StartScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class AppSettingsStartScreenMigrationTest {
    @Test
    fun defaultsAndInvalidValuesOpenToday() {
        assertEquals(StartScreen.TODAY_SCHEDULE, AppSettingsModel().startScreen)
        assertEquals(StartScreen.TODAY_SCHEDULE, StartScreen.fromString(null))
        assertEquals(StartScreen.TODAY_SCHEDULE, StartScreen.fromString("unknown"))
        assertEquals(StartScreen.TODAY_SCHEDULE, AppSettingsModel.fromPreferences(emptyPreferences(), "").startScreen)
    }

    @Test
    fun legacyWeeklyDefaultOpensTodayUntilAnExplicitChoiceIsSaved() = runBlocking {
        val legacy = preferencesOf(AppSettingsModel.KEY_START_SCREEN to "COURSE_SCHEDULE")
        ScheduleTestDatabase(legacy).use { fixture ->
            val settings = fixture.appSettings.getAppSettingsOnce()
            assertEquals(StartScreen.TODAY_SCHEDULE, settings.startScreen)
            fixture.appSettings.insertOrUpdateAppSettings(settings.copy(startScreen = StartScreen.COURSE_SCHEDULE))
            assertEquals(true, fixture.prefs.data.value[AppSettingsModel.KEY_DEFAULT_START_SCREEN_MIGRATED_V10_2])
            val saved = fixture.appSettings.getAppSettingsOnce()
            assertEquals(StartScreen.COURSE_SCHEDULE, saved.startScreen)
            fixture.appSettings.insertOrUpdateAppSettings(saved.copy(reminderEnabled = true))
            assertEquals(StartScreen.COURSE_SCHEDULE, fixture.appSettings.getAppSettingsOnce().startScreen)
        }
    }

    @Test
    fun migratedPreferencesRespectBothScreens() {
        for (screen in StartScreen.entries) {
            val prefs = preferencesOf(
                AppSettingsModel.KEY_START_SCREEN to screen.value,
                AppSettingsModel.KEY_DEFAULT_START_SCREEN_MIGRATED_V10_2 to true
            )
            assertEquals(screen, AppSettingsModel.fromPreferences(prefs, "").startScreen)
        }
    }
}

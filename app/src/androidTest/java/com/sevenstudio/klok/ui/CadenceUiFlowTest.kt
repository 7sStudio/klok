package com.sevenstudio.klok.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.ProgressiveVolumeSection
import com.sevenstudio.klok.ui.common.SunriseMinutesPicker
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeKeypad
import com.sevenstudio.klok.ui.common.VibrationPatternPicker
import com.sevenstudio.klok.ui.home.TotalSilenceCard
import com.sevenstudio.klok.ui.kit.Stepper
import com.sevenstudio.klok.ui.kit.KlokSwitch
import com.sevenstudio.klok.ui.kit.SwipeToDelete
import com.sevenstudio.klok.ui.ringing.AlarmRingingContent
import com.sevenstudio.klok.ui.settings.UpdateDialog
import com.sevenstudio.klok.ui.theme.CadenceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CadenceUiFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun ringingScreen_displaysRemainingGroupAlarmsAndHandlesAwakeSkip() {
        var dismissCount = 0
        var snoozeCount = 0
        var lastSnoozeMinutes: Int? = null
        var awakeSkipCount = 0

        val payload = AlarmTriggerPayload(
            alarmId = 1L,
            groupId = 10L,
            groupName = "Workday Morning",
            groupColor = GroupColor.CORAL,
            groupIcon = GroupIcon.NONE,
            alarmLabel = "First wake-up",
            scheduledHour = 7,
            scheduledMinute = 23,
            triggerEpochMillis = 1_700_000_000_000L,
            snoozeMinutes = 5,
            remainingInGroupTodayCount = 4,
            isWakeUpCheckReRing = true,
        )
        val remaining = listOf(
            AlarmItem(id = 2L, groupId = 10L, hour = 7, minute = 25),
            AlarmItem(id = 3L, groupId = 10L, hour = 7, minute = 27),
            AlarmItem(id = 4L, groupId = 10L, hour = 7, minute = 30),
            AlarmItem(id = 5L, groupId = 10L, hour = 8, minute = 0),
        )

        composeRule.setContent {
            CadenceTheme(forceDark = true, useDynamicColor = false) {
                AlarmRingingContent(
                    payload = payload,
                    remainingAlarms = remaining,
                    remainingCount = 4,
                    settings = AppSettings(
                        use24HourFormat = true,
                        dismissMethod = DismissMethod.TAP,
                        awakeSkipRequiresHold = false,
                    ),
                    onDismiss = { dismissCount++ },
                    onSnooze = { custom ->
                        snoozeCount++
                        lastSnoozeMinutes = custom
                    },
                    onAwakeSkipRemaining = { awakeSkipCount++ },
                )
            }
        }

        composeRule.onNodeWithTag(TestTags.RINGING_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(TestTags.RINGING_GROUP_PILL).assertIsDisplayed()
        composeRule.onNodeWithText("Workday Morning").assertIsDisplayed()
        composeRule.onNodeWithTag(TestTags.RINGING_WAKEUP_CHECK_BANNER).assertIsDisplayed()
        composeRule.onNodeWithTag(TestTags.RINGING_REMAINING_BADGE).assertIsDisplayed()
        composeRule.onNodeWithText("Skip 4 more").assertIsDisplayed()
        composeRule.onNodeWithText("Snooze").assertIsDisplayed()
        composeRule.onNodeWithText("5 min").assertIsDisplayed()

        composeRule.onNodeWithTag(TestTags.RINGING_SNOOZE_BUTTON).performClick()
        assertEquals(1, snoozeCount)
        assertEquals(null, lastSnoozeMinutes)

        composeRule.onNodeWithTag(TestTags.RINGING_AWAKE_SKIP_BUTTON).assertIsDisplayed().performClick()
        assertEquals(1, awakeSkipCount)

        composeRule.onNodeWithTag(TestTags.RINGING_DISMISS_BUTTON).performClick()
        assertEquals(1, dismissCount)
    }

    @Test
    fun ringingScreen_slideDismissAndHoldAwakePreventAccidentalTapsAndRespondToGestures() {
        var dismissCount = 0
        var awakeSkipCount = 0

        val payload = AlarmTriggerPayload(
            alarmId = 2L,
            groupId = 10L,
            groupName = "Heavy Sleeper",
            groupColor = GroupColor.AMBER,
            groupIcon = GroupIcon.NONE,
            scheduledHour = 7,
            scheduledMinute = 25,
            triggerEpochMillis = 1_700_000_000_000L,
            snoozeMinutes = 9,
            remainingInGroupTodayCount = 3,
        )

        composeRule.setContent {
            CadenceTheme(forceDark = true, useDynamicColor = false) {
                AlarmRingingContent(
                    payload = payload,
                    remainingAlarms = emptyList(),
                    remainingCount = 3,
                    settings = AppSettings(
                        use24HourFormat = true,
                        dismissMethod = DismissMethod.SLIDE,
                        awakeSkipRequiresHold = true,
                    ),
                    onDismiss = { dismissCount++ },
                    onSnooze = { _ -> },
                    onAwakeSkipRemaining = { awakeSkipCount++ },
                )
            }
        }

        composeRule.onNodeWithText("Slide to dismiss").assertIsDisplayed()
        composeRule.onNodeWithText("Hold to skip 3 more").assertIsDisplayed()

        // Accidental single taps must NOT trigger guarded Dismiss or I'm Awake
        composeRule.onNodeWithTag(TestTags.RINGING_DISMISS_BUTTON).performClick()
        composeRule.onNodeWithTag(TestTags.RINGING_AWAKE_SKIP_BUTTON).performClick()
        composeRule.waitForIdle()
        assertEquals(0, dismissCount)
        assertEquals(0, awakeSkipCount)

        // Deliberate full slide right dismisses
        composeRule.onNodeWithTag(TestTags.RINGING_DISMISS_BUTTON).performTouchInput {
            swipeRight()
        }
        composeRule.waitForIdle()
        assertEquals(1, dismissCount)

        // Deliberate 1.7s press-and-hold drives Animatable progress to 1.0f and triggers I'm Awake
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag(TestTags.RINGING_AWAKE_SKIP_BUTTON).performTouchInput {
            down(center)
        }
        composeRule.mainClock.advanceTimeBy(1_700L)
        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithTag(TestTags.RINGING_AWAKE_SKIP_BUTTON).performTouchInput {
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, awakeSkipCount)
    }

    @Test
    fun sunrisePreWakeScreen_rendersDawnGlowAndHandlesDismissEarlyAndStartNow() {
        var dismissEarlyCount = 0
        var startNowCount = 0

        val payload = AlarmTriggerPayload(
            alarmId = 7L,
            groupId = 10L,
            groupName = "Morning Sun",
            groupColor = GroupColor.AMBER,
            groupIcon = GroupIcon.NONE,
            alarmLabel = "Wake gently",
            scheduledHour = 6,
            scheduledMinute = 45,
            triggerEpochMillis = 1_700_000_000_000L,
            sunriseMinutes = 3,
        )

        composeRule.setContent {
            CadenceTheme(forceDark = true, useDynamicColor = false) {
                AlarmRingingContent(
                    payload = payload,
                    remainingAlarms = emptyList(),
                    remainingCount = 0,
                    settings = AppSettings(use24HourFormat = true),
                    onDismiss = {},
                    onSnooze = { _ -> },
                    onAwakeSkipRemaining = {},
                    isSunriseMode = true,
                    sunriseProgress = 0.65f,
                    onDismissEarly = { dismissEarlyCount++ },
                    onStartNow = { startNowCount++ },
                )
            }
        }

        composeRule.onNodeWithTag(TestTags.SUNRISE_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("Morning Sun").assertIsDisplayed()
        composeRule.onNodeWithText("06:45").assertIsDisplayed()
        composeRule.onNodeWithText("Dismiss early").assertIsDisplayed()
        composeRule.onNodeWithText("Start now").assertIsDisplayed()

        composeRule.onNodeWithTag(TestTags.SUNRISE_DISMISS_EARLY_BUTTON).performClick()
        assertEquals(1, dismissEarlyCount)

        composeRule.onNodeWithTag(TestTags.SUNRISE_START_NOW_BUTTON).performClick()
        assertEquals(1, startNowCount)
    }

    @Test
    fun expressiveControls_previewSoundAndSelectVibrationAndSunrise() {
        var previewToggles = 0
        var lastPattern = VibrationPattern.STANDARD
        var lastSunrise = 0

        composeRule.setContent {
            CadenceTheme(forceDark = false, useDynamicColor = false) {
                var previewing by remember { mutableStateOf(false) }
                var pattern by remember { mutableStateOf(VibrationPattern.STANDARD) }
                var sunrise by remember { mutableIntStateOf(0) }

                androidx.compose.foundation.layout.Column {
                    ProgressiveVolumeSection(
                        enabled = true,
                        startPercent = 20,
                        maxPercent = 90,
                        rampSeconds = 30,
                        onEnabledChange = {},
                        onStartPercentChange = {},
                        onMaxPercentChange = {},
                        onRampSecondsChange = {},
                        isPreviewing = previewing,
                        previewEnabled = true,
                        onTogglePreview = {
                            previewToggles++
                            previewing = !previewing
                        },
                    )
                    VibrationPatternPicker(
                        selected = pattern,
                        onSelect = {
                            pattern = it
                            lastPattern = it
                        },
                    )
                    SunriseMinutesPicker(
                        selectedMinutes = sunrise,
                        onSelect = {
                            sunrise = it
                            lastSunrise = it
                        },
                    )
                }
            }
        }

        composeRule.onNodeWithTag(TestTags.SOUND_PREVIEW_BUTTON).assertIsDisplayed().performClick()
        assertTrue(previewToggles == 1)

        composeRule.onNodeWithTag(TestTags.vibrationPatternChip(VibrationPattern.HEARTBEAT.name))
            .performClick()
        assertEquals(VibrationPattern.HEARTBEAT, lastPattern)

        composeRule.onNodeWithTag(TestTags.sunriseChip(3)).performClick()
        assertEquals(3, lastSunrise)
    }

    @Test
    fun ringingScreen_rendersWeatherBackdropAndHidesGradualVolumeIndicator() {
        val payload = AlarmTriggerPayload(
            alarmId = 9L,
            groupId = 10L,
            groupName = "Morning",
            groupColor = GroupColor.INDIGO,
            groupIcon = GroupIcon.NONE,
            scheduledHour = 7,
            scheduledMinute = 0,
            triggerEpochMillis = 1_700_000_000_000L,
            progressiveVolumeEnabled = true,
            progressiveStartPercent = 20,
            progressiveMaxPercent = 90,
        )
        val weather = WeatherSnapshot(
            cityName = "Algiers",
            temperatureCelsius = 21.0,
            condition = WeatherCondition.RAIN,
            isDay = true,
            fetchedAtEpochMillis = 1_700_000_000_000L,
        )

        composeRule.setContent {
            CadenceTheme(forceDark = true, useDynamicColor = false) {
                AlarmRingingContent(
                    payload = payload,
                    remainingAlarms = emptyList(),
                    remainingCount = 0,
                    settings = AppSettings(
                        use24HourFormat = true,
                        weatherBackdropEnabled = true,
                    ),
                    weatherSnapshot = weather,
                    onDismiss = {},
                    onSnooze = { _ -> },
                    onAwakeSkipRemaining = {},
                )
            }
        }

        composeRule.onNodeWithTag(TestTags.RINGING_WEATHER_BACKDROP).assertIsDisplayed()
        composeRule.onNodeWithTag(TestTags.RINGING_WEATHER_LABEL).assertIsDisplayed()
        composeRule.onNodeWithText("Rain, 21\u00B0").assertIsDisplayed()
        composeRule.onNodeWithText("Gradual volume", substring = true).assertDoesNotExist()
    }

    @Test
    fun totalSilenceCard_canBeDeclinedOnlyWhileNoAlarmIsAtRisk() {
        var muted by mutableStateOf(false)
        var allowed = 0
        var declined = 0
        composeRule.setContent {
            CadenceTheme(forceDark = false, useDynamicColor = false) {
                TotalSilenceCard(nextAlarmMuted = muted, onAllow = { allowed++ }, onNotNow = { declined++ })
            }
        }
        composeRule.onNodeWithText("Ring even in Total silence?").assertIsDisplayed()
        composeRule.onNodeWithText("Not now").performClick()
        muted = true
        composeRule.onNodeWithText("Your next alarm will make no sound").assertIsDisplayed()
        composeRule.onNodeWithText("Not now").assertDoesNotExist()
        composeRule.onNodeWithText("Allow").performClick()
        assertEquals(1, declined)
        assertEquals(1, allowed)
    }

    @Test
    fun updateDialog_rendersFormattedMarkdownWithoutRawSyntax() {
        val release = ReleaseInfo(
            versionName = "1.2.0",
            notes = "### Highlights\n- **Material 3** hero polish\n- Supports `METEO_FRANCE`",
            apkUrl = "https://github.com/7sStudio/klok/releases/download/v1.2.0/klok.apk",
            apkSizeBytes = 5_200_000L,
        )

        composeRule.setContent {
            CadenceTheme(forceDark = false, useDynamicColor = false) {
                UpdateDialog(
                    state = UpdateState.Available(release),
                    onDownload = {},
                    onRequestInstallPermission = {},
                    onInstallApk = {},
                    onSkipVersion = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag(TestTags.UPDATE_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(TestTags.UPDATE_MARKDOWN_NOTES).assertIsDisplayed()
        composeRule.onNodeWithText("Highlights").assertIsDisplayed()
        composeRule.onNodeWithText("###", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("**", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("`", substring = true).assertDoesNotExist()
    }

    @Test
    fun klokSwitch_isASwitchToAccessibilityAndToggles() {
        var on by mutableStateOf(false)
        composeRule.setContent {
            CadenceTheme { KlokSwitch(on, { on = it }, description = "Workday") }
        }
        val switch = composeRule.onNodeWithContentDescription("Workday")
        switch.assertIsOff().performClick()
        assertTrue(on)
        switch.assertIsOn()
    }

    @Test
    fun ringingScreen_holdAndSumAreRequiredWhenChosen() {
        var dismissed = 0
        val payload = AlarmTriggerPayload(
            alarmId = 11L, groupId = -1L, groupName = "", scheduledHour = 7, scheduledMinute = 0,
            triggerEpochMillis = 1_700_000_000_000L,
        )
        var method by mutableStateOf(DismissMethod.HOLD)
        composeRule.setContent {
            CadenceTheme(forceDark = true) {
                AlarmRingingContent(
                    payload = payload, remainingAlarms = emptyList(), remainingCount = 0,
                    settings = AppSettings(use24HourFormat = true, dismissMethod = method),
                    onDismiss = { dismissed++ }, onSnooze = {}, onAwakeSkipRemaining = {},
                )
            }
        }
        val dismiss = composeRule.onNodeWithTag(TestTags.RINGING_DISMISS_BUTTON)
        dismiss.performClick()
        composeRule.waitForIdle()
        assertEquals("A tap must not be enough", 0, dismissed)

        method = DismissMethod.MATH_EASY
        composeRule.waitForIdle()
        dismiss.performClick()
        composeRule.onNodeWithTag(TestTags.RINGING_MATH_DIALOG).assertIsDisplayed()
        assertEquals(0, dismissed)
    }

    @Test
    fun stepper_stepsOnATouchAndRunsWhileHeld() {
        var value by mutableIntStateOf(0)
        composeRule.setContent {
            CadenceTheme { Stepper("$value", "minutes", onLess = { value-- }, onMore = { value++ }) }
        }
        val more = composeRule.onNodeWithContentDescription("More, minutes")
        more.performClick()
        composeRule.waitForIdle()
        assertEquals(1, value)

        composeRule.mainClock.autoAdvance = false
        more.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(2_000L)
        more.performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertTrue("Holding must keep stepping, got $value", value > 8)
        val settled = value
        composeRule.mainClock.advanceTimeBy(1_000L)
        assertEquals("Letting go must stop it", settled, value)
    }

    @Test
    fun keypad_typesATimeAndRefusesWhatIsNone() {
        var set: Int? = null
        composeRule.setContent { CadenceTheme { TimeKeypad(minutes = 6 * 60, use24Hour = false, onSet = { set = it }) } }
        for (key in listOf("7", "3")) composeRule.onNodeWithTag(TestTags.keypadKey(key)).performClick()
        composeRule.onNodeWithTag(TestTags.KEYPAD_SET).assertIsNotEnabled()
        composeRule.onNodeWithTag(TestTags.keypadKey("5")).performClick()
        composeRule.onNodeWithTag(TestTags.keypadKey("1")).assertIsNotEnabled()
        composeRule.onNodeWithText("7:35").assertIsDisplayed()
        composeRule.onNodeWithTag(TestTags.KEYPAD_PM).performClick()
        composeRule.onNodeWithTag(TestTags.KEYPAD_SET).performClick()
        assertEquals(19 * 60 + 35, set)
    }

    @Test
    fun swipeToDelete_needsALongPushToTheLeft() {
        var deleted = 0
        composeRule.setContent {
            CadenceTheme { SwipeToDelete("Delete", onDelete = { deleted++ }) { Box(Modifier.fillMaxWidth().height(120.dp).testTag("card")) } }
        }
        val card = composeRule.onNodeWithTag("card")
        fun push(by: Float) = card.performTouchInput {
            val from = if (by < 0f) centerRight.copy(x = right * 0.9f) else centerLeft.copy(x = right * 0.1f)
            swipe(from, from.copy(x = from.x + right * by), durationMillis = 900)
        }
        push(0.7f)
        composeRule.waitForIdle()
        push(-0.2f)
        composeRule.waitForIdle()
        assertEquals("Too short, or the wrong way", 0, deleted)
        push(-0.7f)
        composeRule.waitForIdle()
        assertEquals(1, deleted)
    }
}

package com.bas080.autosleepdroid

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.Sensor
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.SensorBuilder
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.shadows.ShadowToast
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainServiceTest {

    private lateinit var context: Context
    private lateinit var preferences: SharedPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        preferences = context.getSharedPreferences("sleep_timer", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
    }

    @Test
    fun testServiceCreation() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        assertNotNull(service)
    }

    @Test
    fun testServiceCreationAlwaysPostsForegroundNotification() {
        preferences.edit()
            .putBoolean("active", true)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        assertNotNull(service)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        assertNotNull("Ongoing notification should always be posted", shadowNotificationManager.getNotification(1001))
    }

    @Test
    fun testTurnOnActionPersistsState() {
        preferences.edit()
            .putBoolean("active", false)
            .putInt("duration_minutes", 30)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val turnOnIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_TURN_ON)

        service.onStartCommand(turnOnIntent, 0, 1)

        assertTrue(preferences.getBoolean("active", false))
    }

    @Test
    fun testAlarmExpiryActionTriggersFade() {
        preferences.edit()
            .putBoolean("active", true)
            .putInt("duration_minutes", 10)
            .putLong("timer_ends_at", System.currentTimeMillis() - 1000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val alarmIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_ALARM_EXPIRY)

        service.onStartCommand(alarmIntent, 0, 1)
        assertNotNull(service)
    }

    @Test
    fun testTurnOffActionPersistsState() {
        preferences.edit()
            .putBoolean("active", true)
            .putInt("duration_minutes", 30)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val turnOffIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_TURN_OFF)

        service.onStartCommand(turnOffIntent, 0, 1)

        assertFalse(preferences.getBoolean("active", true))
    }

    @Test
    fun testParseDurationMinutes() {
        assertEquals(30, MainService.parseDurationMinutes("30"))
        assertEquals(60, MainService.parseDurationMinutes("1h"))
        assertEquals(120, MainService.parseDurationMinutes("2H"))
        assertEquals(135, MainService.parseDurationMinutes("2h15m"))
        assertEquals(450, MainService.parseDurationMinutes("7h30m"))
        assertEquals(450, MainService.parseDurationMinutes("7h 30m"))
        assertEquals(75, MainService.parseDurationMinutes("1 h 15 m"))
        assertEquals(130, MainService.parseDurationMinutes("2h10m5s"))
        assertEquals(15, MainService.parseDurationMinutes("15m30s"))
        assertEquals(-1, MainService.parseDurationMinutes("10x10h4m"))
        assertEquals(-1, MainService.parseDurationMinutes("10m10"))
        assertEquals(-1, MainService.parseDurationMinutes("10h20h"))
        assertEquals(-1, MainService.parseDurationMinutes("abc"))
        assertEquals(-1, MainService.parseDurationMinutes(null))
        assertEquals(-1, MainService.parseDurationMinutes("  "))
    }

    @Test
    fun testNotificationClickIntentLaunchesMainActivityWhenOutsideAwakeWindow() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", false)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        val notification = shadowNotificationManager.getNotification(1001)
        assertNotNull(notification)

        val shadowPendingIntent = Shadows.shadowOf(notification.contentIntent)
        assertTrue("Content intent outside awake window must be an Activity PendingIntent", shadowPendingIntent.isActivity)
        val intent = shadowPendingIntent.savedIntent
        assertEquals(MainActivity::class.java.name, intent.component?.className)
    }

    @Test
    fun testNotificationClickIntentOpensMainActivityWhenInAwakeWindow() {
        val now = System.currentTimeMillis()
        val calWake = Calendar.getInstance()
        calWake.timeInMillis = now
        val wakeHour = calWake.get(Calendar.HOUR_OF_DAY)
        val wakeMin = calWake.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", wakeHour)
            .putInt("wake_up_goal_minute", wakeMin)
            .putInt("current_wake_hour", wakeHour)
            .putInt("current_wake_minute", wakeMin)
            .putLong("sleep_start_time_ms", now - 4 * 3600_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        val notification = shadowNotificationManager.getNotification(1001)
        assertNotNull(notification)

        val shadowPendingIntent = Shadows.shadowOf(notification.contentIntent)
        assertTrue("Content intent in awake window must be an Activity PendingIntent", shadowPendingIntent.isActivity)
        val intent = shadowPendingIntent.savedIntent
        assertEquals(MainActivity::class.java.name, intent.component?.className)
    }

    @Test
    fun testNotificationShowsTextOnlyContentWhenRinging() {
        preferences.edit()
            .putBoolean(PreferenceKeys.KEY_WAKEUP_ALARM_RINGING, true)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        val notification = shadowNotificationManager.getNotification(1001)
        assertNotNull(notification)

        val title = notification.extras.getString(Notification.EXTRA_TITLE)
        val text = notification.extras.getString(Notification.EXTRA_TEXT)
        assertEquals(context.getString(R.string.app_name), title)
        assertEquals(context.getString(R.string.wakeup_alarm_text), text)
        assertFalse("Notification text must not contain emoji", text!!.contains("\u23F0") || text.contains("\u23F8"))
        assertTrue(Shadows.shadowOf(notification.contentIntent).isActivity)
    }


    @Test
    fun testFadeOutStepDoesNotCancelFadeWhenVolumeUpdates() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val audioManagerField = MainService::class.java.getDeclaredField("audioManager")
        audioManagerField.isAccessible = true
        val audioManager = audioManagerField.get(service) as android.media.AudioManager
        audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 10, 0)

        service.beginFadeOut(10)

        val runFadeStepMethod = MainService::class.java.getDeclaredMethod("runFadeStep")
        runFadeStepMethod.isAccessible = true

        runFadeStepMethod.invoke(service)

        assertTrue(service.isFading)
    }

    @Test
    fun testVolumeKeySnoozesRingingWakeUpAlarm() {
        preferences.edit()
            .putBoolean("show_notification", true)
            .putBoolean("wake_up_goal_enabled", true)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)

        val triggerIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY)
        service.onStartCommand(triggerIntent, 0, 1)

        assertNotNull(shadowNotificationManager.getNotification(1001))

        val receiverField = MainService::class.java.getDeclaredField("volumeReceiver")
        receiverField.isAccessible = true
        val receiver = receiverField.get(service) as android.content.BroadcastReceiver?
        assertNotNull(receiver)
        receiver?.onReceive(service, Intent("android.media.VOLUME_CHANGED_ACTION"))

        val snoozedNotification = shadowNotificationManager.getNotification(1001)
        assertNotNull(snoozedNotification)
        assertTrue("Notification content text when snoozed via volume key should contain 'Snoozed until'",
            snoozedNotification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Snoozed until"))
    }

    @Test
    fun testSnoozeWakeUpAlarmWorksWithBothVolumeUpAndVolumeDownIntents() {
        preferences.edit()
            .putBoolean("show_notification", true)
            .putBoolean("wake_up_goal_enabled", true)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)

        val receiverField = MainService::class.java.getDeclaredField("volumeReceiver")
        receiverField.isAccessible = true

        // 1) Test Volume UP broadcast intent while ringing
        val triggerIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY)
        service.onStartCommand(triggerIntent, 0, 1)

        var receiver = receiverField.get(service) as android.content.BroadcastReceiver?
        assertNotNull(receiver)
        val volumeUpIntent = Intent("android.media.VOLUME_CHANGED_ACTION").apply {
            putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", android.media.AudioManager.STREAM_MUSIC)
            putExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", 8)
            putExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", 7)
        }
        receiver?.onReceive(service, volumeUpIntent)

        var snoozedNotification = shadowNotificationManager.getNotification(1001)
        assertNotNull(snoozedNotification)
        assertTrue("Notification text when snoozed via Volume UP should contain 'Snoozed until'",
            snoozedNotification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Snoozed until"))

        // 2) Trigger alarm again and test Volume DOWN broadcast intent
        service.onStartCommand(triggerIntent, 0, 1)
        receiver = receiverField.get(service) as android.content.BroadcastReceiver?
        assertNotNull(receiver)
        val volumeDownIntent = Intent("android.media.VOLUME_CHANGED_ACTION").apply {
            putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", android.media.AudioManager.STREAM_MUSIC)
            putExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", 6)
            putExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", 7)
        }
        receiver?.onReceive(service, volumeDownIntent)

        snoozedNotification = shadowNotificationManager.getNotification(1001)
        assertNotNull(snoozedNotification)
        assertTrue("Notification text when snoozed via Volume DOWN should contain 'Snoozed until'",
            snoozedNotification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Snoozed until"))
    }

    @Test
    fun testActiveTimerResetWorksWithBothVolumeUpAndVolumeDown() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val now = System.currentTimeMillis()
        val initialEndsAt = now + 30 * 60_000L
        service.startTimer(30, initialEndsAt, true)
        assertEquals(MainService.State.ACTIVE, service.state)
        assertEquals(initialEndsAt, service.timerEndsAt)

        // 1) Test Volume UP (volume increases from 5 to 7)
        val volumeUpTime = now + 5000L
        service.onVolumeChanged(7, volumeUpTime)
        val expectedEndsAtVolumeUp = volumeUpTime + 30 * 60_000L
        assertTrue("Timer expiration must be reset on Volume UP",
            Math.abs(expectedEndsAtVolumeUp - service.timerEndsAt) < 1000L)

        // 2) Test Volume DOWN (volume decreases from 7 to 4)
        val volumeDownTime = now + 10000L
        service.onVolumeChanged(4, volumeDownTime)
        val expectedEndsAtVolumeDown = volumeDownTime + 30 * 60_000L
        assertTrue("Timer expiration must be reset on Volume DOWN",
            Math.abs(expectedEndsAtVolumeDown - service.timerEndsAt) < 1000L)
    }

    @Test
    fun testFadingTimerResetWorksWithBothVolumeUpAndVolumeDown() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val now = System.currentTimeMillis()
        service.initializeTimerState(MainService.InitialStateParams(true, 30, now - 1000L, 10, true), now)

        // 1) Verify initial fade state
        assertTrue("Timer should be in FADING state", service.isFading)

        // Test Volume UP during fade (volume increases from 10 to 12)
        val volumeUpTime = now + 1000L
        service.onVolumeChanged(12, volumeUpTime)
        assertFalse("Fade must be cancelled on Volume UP", service.isFading)
        assertEquals("Timer state must return to ACTIVE after Volume UP reset", MainService.State.ACTIVE, service.state)
        assertTrue("Timer expiration must be reset on Volume UP from fade",
            service.timerEndsAt > now + 25 * 60_000L)

        // 2) Start fade again
        service.beginFadeOut(10)
        assertTrue("Timer should be in FADING state again", service.isFading)

        // Test Volume DOWN during fade (volume decreases from 10 to 8)
        val volumeDownTime = now + 2000L
        service.onVolumeChanged(8, volumeDownTime)
        assertFalse("Fade must be cancelled on Volume DOWN", service.isFading)
        assertEquals("Timer state must return to ACTIVE after Volume DOWN reset", MainService.State.ACTIVE, service.state)
        assertTrue("Timer expiration must be reset on Volume DOWN from fade",
            service.timerEndsAt > now + 25 * 60_000L)
    }

    @Test
    fun testDisablingSleepTimerPreservesScheduledWakeAlarm() {
        preferences.edit()
            .putBoolean("active", true)
            .putBoolean("show_notification", true)
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val triggerIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY)
        service.onStartCommand(triggerIntent, 0, 1)

        assertTrue(preferences.contains(MainService.KEY_WAKEUP_LAST_SCHEDULED_MS))

        val turnOffIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_TURN_OFF)
        service.onStartCommand(turnOffIntent, 0, 1)

        assertFalse(preferences.getBoolean("active", true))
        assertTrue(preferences.contains(MainService.KEY_WAKEUP_LAST_SCHEDULED_MS))
    }

    @Test
    fun testAwakeActionSetsCurrentWakeTimeToDismissalTime() {
        preferences.edit()
            .putBoolean("active", false)
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .putInt("current_wake_hour", 7)
            .putInt("current_wake_minute", 30)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val awakeIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_AWAKE)
        service.onStartCommand(awakeIntent, 0, 1)

        val (expectedHour, expectedMin) = PreferenceComputations.calculateNextWakeTime(7, 30, 6, 30)
        assertEquals(expectedHour, preferences.getInt("current_wake_hour", -1))
        assertEquals(expectedMin, preferences.getInt("current_wake_minute", -1))
    }

    @Test
    fun testFadeVolumeStateConsistencyDuringStreamVolumeSet() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val audioManagerField = MainService::class.java.getDeclaredField("audioManager")
        audioManagerField.isAccessible = true
        val audioManager = audioManagerField.get(service) as android.media.AudioManager
        audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 10, 0)

        service.beginFadeOut(10)

        val runFadeStepMethod = MainService::class.java.getDeclaredMethod("runFadeStep")
        runFadeStepMethod.isAccessible = true

        runFadeStepMethod.invoke(service)

        val currentVolume = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)

        assertEquals("lastObservedVolume must match updated stream volume", currentVolume, service.lastObservedVolume)
        assertTrue("Fade should not be cancelled during fade step volume update", service.isFading)
    }

    @Test
    fun testEnsureAudibleAlarmStreamVolume() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager?
        if (am != null) {
            am.setStreamVolume(android.media.AudioManager.STREAM_ALARM, 0, 0)

            val ensureVolMethod = MainService::class.java.getDeclaredMethod("ensureAudibleAlarmStreamVolume")
            ensureVolMethod.isAccessible = true
            ensureVolMethod.invoke(service)

            val maxVol = am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)
            val expectedMinVol = Math.max(1, Math.round(maxVol * 0.85f))
            assertEquals("STREAM_ALARM volume should be raised to minimum audible volume if muted",
                expectedMinVol, am.getStreamVolume(android.media.AudioManager.STREAM_ALARM))
        }
    }

    @Test
    fun testOnPlaybackStateChangedRecordsSleepStartTimeOnMediaPauseWhileActive() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val now = System.currentTimeMillis()
        service.initializeTimerState(MainService.InitialStateParams(true, 20, now + 1200_000L, 10, true), now)
        assertEquals(MainService.State.ACTIVE, service.state)

        service.onPlaybackStateChanged(true, now)
        assertFalse("sleep_start_time_ms should not be set yet while playing", preferences.contains("sleep_start_time_ms"))

        val pauseTime = now + 60_000L
        service.onPlaybackStateChanged(false, pauseTime)

        assertEquals("sleep_start_time_ms should be recorded when media is paused while active",
            pauseTime, preferences.getLong("sleep_start_time_ms", 0L))
    }

    @Test
    fun testSleepStartTimeIsNotOverwrittenByLaterMediaPauses() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val now = System.currentTimeMillis()
        service.initializeTimerState(MainService.InitialStateParams(true, 20, now + 1200_000L, 10, true), now)
        assertEquals(MainService.State.ACTIVE, service.state)

        service.onPlaybackStateChanged(true, now)
        val firstStop = now + 60_000L
        service.onPlaybackStateChanged(false, firstStop)
        assertEquals("First media pause of the session records the sleep start",
            firstStop, preferences.getLong("sleep_start_time_ms", 0L))

        service.onPlaybackStateChanged(true, firstStop)
        val secondStop = firstStop + 45_000L
        service.onPlaybackStateChanged(false, secondStop)
        assertEquals("Rapid skip storms must not move the sleep start",
            firstStop, preferences.getLong("sleep_start_time_ms", 0L))

        service.onPlaybackStateChanged(true, secondStop)
        val staleStop = secondStop + 15 * 3600_000L
        service.onPlaybackStateChanged(false, staleStop)
        assertEquals("A stale session (>14h) starts a new recording",
            staleStop, preferences.getLong("sleep_start_time_ms", 0L))
    }

    private fun audioPlaybackCallbackField(service: MainService): Any? {
        val field = MainService::class.java.getDeclaredField("audioPlaybackCallback")
        field.isAccessible = true
        return field.get(service)
    }

    @Test
    fun testTimerOffStateRegistersNoPlaybackCallback() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        // Overnight auto-DND cycle ends here: timer expired, media paused, volume restored -> WAITING (armed).
        val now = System.currentTimeMillis()
        service.initializeTimerState(MainService.InitialStateParams(true, 20, 0L, 10, false), now)
        assertEquals(MainService.State.WAITING, service.state)
        assertNotNull("WAITING state registers the playback callback", audioPlaybackCallbackField(service))

        // Morning: DND goes off -> the timer turns off and must tear the listener down.
        service.handleTurnOff(false)
        assertEquals(MainService.State.OFF, service.state)
        assertNull("OFF state must not keep the playback callback registered", audioPlaybackCallbackField(service))
    }

    @Test
    fun testPlaybackEventsInOffStateLogNothingAndStayUnregistered() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        val context = ApplicationProvider.getApplicationContext<Context>()

        val now = System.currentTimeMillis()
        service.initializeTimerState(MainService.InitialStateParams(true, 20, 0L, 10, false), now)
        service.handleTurnOff(false)

        EventLogger.clear(context)
        val before = EventLogger.getEvents(context)

        // Stray deliveries (leaked callback or the alarm tone being counted as music) must be silent
        // and must self-heal: no log entries, state stays OFF, callback stays unregistered.
        service.onPlaybackStateChanged(true, now + 1000L)
        service.onPlaybackStateChanged(false, now + 2000L)

        val after = EventLogger.getEvents(context)
        assertEquals("Playback events in OFF state must not log", before, after)
        assertEquals("Playback events in OFF state must not change the state",
            MainService.State.OFF, service.state)
        assertNull("Playback events in OFF state must keep the callback unregistered",
            audioPlaybackCallbackField(service))
    }

    @Test
    fun testWaitingStateStillArmsTimerOnPlaybackStart() {
        // Guard must not break the WAITING -> ACTIVE arming path.
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val now = System.currentTimeMillis()
        service.initializeTimerState(MainService.InitialStateParams(true, 20, 0L, 10, false), now)

        service.onPlaybackStateChanged(true, now + 1000L)
        assertEquals(MainService.State.ACTIVE, service.state)
        val expectedEndsAt = now + 1000L + 20 * 60_000L
        assertTrue("WAITING must arm the timer on playback start",
            Math.abs(expectedEndsAt - service.timerEndsAt) < 1000L)
    }

    @Test
    fun testPauseMediaDispatchesMediaSessionPauseWithoutHoldingFocus() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val audioManagerField = MainService::class.java.getDeclaredField("audioManager")
        audioManagerField.isAccessible = true
        val audioManager = audioManagerField.get(service) as android.media.AudioManager
        val shadowAudioManager = Shadows.shadowOf(audioManager)

        service.onPauseMedia()

        val events = shadowAudioManager.dispatchedMediaKeyEvents
        assertEquals("A media pause key down and up must be dispatched", 2, events.size)
        assertTrue("Dispatched events must be media pause key events",
            events.all { it.keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE })
        assertEquals("First event must be the key down",
            android.view.KeyEvent.ACTION_DOWN, events[0].action)
        assertEquals("Second event must be the key up",
            android.view.KeyEvent.ACTION_UP, events[1].action)
        assertNull("No audio focus may be held or abandoned by the media pause",
            shadowAudioManager.lastAbandonedAudioFocusRequest)

        service.handleTurnOff(false)

        assertEquals("Turn-off must not dispatch additional media keys",
            2, shadowAudioManager.dispatchedMediaKeyEvents.size)
    }

    @Test
    fun testRunWakeUpAlarmCrescendoStepAppliesQuadraticGain() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val ringingField = MainService::class.java.getDeclaredField("isWakeUpAlarmRinging")
        ringingField.isAccessible = true
        ringingField.setBoolean(service, true)

        val ringtoneField = MainService::class.java.getDeclaredField("currentAlarmRingtone")
        ringtoneField.isAccessible = true
        val constructor = android.media.Ringtone::class.java.getDeclaredConstructor(Context::class.java, Boolean::class.javaPrimitiveType)
        constructor.isAccessible = true
        val mockRingtone = constructor.newInstance(context, false)
        ringtoneField.set(service, mockRingtone)

        val startTimeField = MainService::class.java.getDeclaredField("alarmCrescendoStartTimeMs")
        startTimeField.isAccessible = true
        val ninetySecondsAgo = System.currentTimeMillis() - 90_000L
        startTimeField.setLong(service, ninetySecondsAgo)

        val crescendoStepMethod = MainService::class.java.getDeclaredMethod("runWakeUpAlarmCrescendoStep")
        crescendoStepMethod.isAccessible = true
        crescendoStepMethod.invoke(service)

        if (android.os.Build.VERSION.SDK_INT >= 28) {
            assertEquals("Ringtone volume at 50% time should be 0.25 (quadratic gain)", 0.25f, mockRingtone.volume, 0.05f)
        }
    }

    @Test
    fun testWakeUpAlarmAudioAttributesConfiguredAsAlarmToBypassDnd() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager?
        am?.setStreamVolume(android.media.AudioManager.STREAM_ALARM, 0, 0)

        val playMethod = MainService::class.java.getDeclaredMethod("playWakeUpAlarmSound")
        playMethod.isAccessible = true
        playMethod.invoke(service)

        val playerField = MainService::class.java.getDeclaredField("alarmMediaPlayer")
        playerField.isAccessible = true
        val player = playerField.get(service) as android.media.MediaPlayer?

        val ringtoneField = MainService::class.java.getDeclaredField("currentAlarmRingtone")
        ringtoneField.isAccessible = true
        val ringtone = ringtoneField.get(service) as android.media.Ringtone?

        assertTrue("Either alarmMediaPlayer or currentAlarmRingtone must be active", player != null || ringtone != null)

        if (am != null) {
            val maxVol = am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)
            val expectedMinVol = Math.max(1, Math.round(maxVol * 0.85f))
            assertEquals("STREAM_ALARM volume should be raised to audible volume when alarm plays",
                expectedMinVol, am.getStreamVolume(android.media.AudioManager.STREAM_ALARM))
        }
    }

    @Test
    fun testWakeUpAlarmHappyPathFullLifecycle() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .putInt("current_wake_hour", 7)
            .putInt("current_wake_minute", 0)
            .putInt("min_sleep_duration_minutes", 450)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val now = System.currentTimeMillis()
        val cal = MainService.calculateScheduledAlarm(context, now, 0L)
        assertNotNull("Scheduled alarm calendar must not be null when goal is enabled", cal)
        assertTrue("Scheduled alarm time must be in the future", cal!!.timeInMillis > now)

        val triggerIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY)
        service.onStartCommand(triggerIntent, 0, 1)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        val ringingNotification = shadowNotificationManager.getNotification(1001)
        assertNotNull("Ringing notification must be displayed when wake alarm triggers", ringingNotification)
        assertEquals(context.getString(R.string.app_name), ringingNotification.extras.getCharSequence(Notification.EXTRA_TITLE))

        val awakeIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_AWAKE)
        service.onStartCommand(awakeIntent, 0, 1)

        val savedHour = preferences.getInt("current_wake_hour", -1)
        val savedMin = preferences.getInt("current_wake_minute", -1)
        val (expectedHour, expectedMin) = PreferenceComputations.calculateNextWakeTime(7, 0, 6, 30)

        assertEquals("Saved hour must match elastic step calculation", expectedHour, savedHour)
        assertEquals("Saved min must match elastic step calculation", expectedMin, savedMin)

        assertTrue("Next daily alarm timestamp must be saved in preferences",
            preferences.contains(MainService.KEY_WAKEUP_LAST_SCHEDULED_MS))
    }

    @Test
    fun testWakeUpAlarmTriggersNextDailyAlarm() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .putInt("min_sleep_duration_minutes", 450)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val beforeMs = System.currentTimeMillis()

        val triggerIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY)
        service.onStartCommand(triggerIntent, 0, 1)

        val scheduledMs = preferences.getLong(MainService.KEY_WAKEUP_LAST_SCHEDULED_MS, 0L)
        assertTrue("Next daily alarm must be scheduled after current alarm rings", scheduledMs > beforeMs)
    }

    @Test
    fun testCalculateScheduledAlarmAllowsNextDayGoal() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .putInt("min_sleep_duration_minutes", 450)
            .commit()

        val now = System.currentTimeMillis()
        val cal = MainService.calculateScheduledAlarm(context, now, 0L)
        assertNotNull("calculateScheduledAlarm should return scheduled Calendar for daily goal", cal)
        assertTrue("Scheduled alarm must be in the future", cal!!.timeInMillis > now)
    }

    @Test
    fun testCalculateScheduledAlarmReturnsNullWhenWakeUpGoalDisabledEvenIfAutoTimerEnabled() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", false)
            .putBoolean("auto_timer_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .commit()

        val now = System.currentTimeMillis()
        val cal = MainService.calculateScheduledAlarm(context, now, 0L)
        assertEquals("calculateScheduledAlarm must return null when wake_up_goal_enabled is false", null, cal)
    }

    @Test
    fun testCalculateScheduledAlarmPrioritizesActiveTimerEndsAtForMinimumSleepSafeguard() {
        val fixedNowCal = Calendar.getInstance()
        fixedNowCal.set(2025, Calendar.JANUARY, 1, 22, 0, 0)
        fixedNowCal.set(Calendar.MILLISECOND, 0)
        val now = fixedNowCal.timeInMillis

        val minSleepMin = 450
        val timerDurationMin = 30
        val timerEndsAt = now + 3 * 3600_000L

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .putInt("current_wake_hour", 6)
            .putInt("current_wake_minute", 30)
            .putInt("min_sleep_duration_minutes", minSleepMin)
            .putInt("duration_minutes", timerDurationMin)
            .putLong("sleep_start_time_ms", now - 2 * 3600_000L)
            .commit()

        val cal = MainService.calculateScheduledAlarm(context, now, timerEndsAt)
        assertNotNull(cal)

        val expectedWakeMs = timerEndsAt + (minSleepMin - timerDurationMin) * 60_000L
        assertTrue("Scheduled alarm time must match active timer expiration safeguard",
            Math.abs(expectedWakeMs - cal!!.timeInMillis) < 1000L)
    }

    @Test
    fun testWakeUpAlarmRingingNotificationShowsSingleToggleActionAndInstructions() {
        preferences.edit().putBoolean("show_notification", true).putBoolean("wake_up_goal_enabled", true).commit()
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)

        val triggerIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY)
        service.onStartCommand(triggerIntent, 0, 1)

        val wakeUpNotification = shadowNotificationManager.getNotification(1001)
        assertNotNull(wakeUpNotification)

        val contentText = wakeUpNotification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue("Notification content text when alarm is ringing should inform user how to snooze: $contentText",
            contentText.contains("Alarm ringing"))

        assertEquals("Notification should feature 1 action (Disable/Enable toggle)", 1, wakeUpNotification.actions.size)
        assertEquals(context.getString(R.string.action_turn_off), wakeUpNotification.actions[0].title.toString())
    }

    @Test
    fun testTimerOffNotificationShowsWakeUpAlarmStatusWhenWakeAlarmIsEnabled() {
        val cal = Calendar.getInstance()
        cal.add(Calendar.HOUR_OF_DAY, 8)
        val targetHour = cal.get(Calendar.HOUR_OF_DAY)
        val targetMin = cal.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("active", false)
            .putBoolean("show_notification", true)
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", targetHour)
            .putInt("wake_up_goal_minute", targetMin)
            .putInt("current_wake_hour", targetHour)
            .putInt("current_wake_minute", targetMin)
            .putInt("duration_minutes", 20)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        val notification = shadowNotificationManager.getNotification(1001)
        assertNotNull(notification)

        val contentText = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue("Notification text when timer is off and wake alarm is enabled should contain 'Alarm at': $contentText",
            contentText.contains("Alarm at"))
    }

    @Test
    fun testResettingSleepTimerUpdatesTimerStartTimeMs() {
        val initialStartTime = System.currentTimeMillis() - 600_000L
        preferences.edit()
            .putBoolean("active", true)
            .putInt("duration_minutes", 30)
            .putLong("timer_start_time_ms", initialStartTime)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val resetTime = System.currentTimeMillis()
        service.onTimerRescheduled()

        val updatedStartTime = preferences.getLong("timer_start_time_ms", 0L)
        assertTrue("timer_start_time_ms must be updated when timer is reset/rescheduled", updatedStartTime >= resetTime)
    }

    @Test
    fun testResettingSleepTimerWithinWindowUpdatesSleepStartTimeMs() {
        val now = System.currentTimeMillis()
        val minSleepMin = 450

        val calCurrent = Calendar.getInstance()
        calCurrent.timeInMillis = now + 5 * 3600_000L
        val currentHour = calCurrent.get(Calendar.HOUR_OF_DAY)
        val currentMin = calCurrent.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", currentHour)
            .putInt("wake_up_goal_minute", currentMin)
            .putInt("current_wake_hour", currentHour)
            .putInt("current_wake_minute", currentMin)
            .putInt("min_sleep_duration_minutes", minSleepMin)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.onTimerRescheduled()

        val updatedSleepStartTime = preferences.getLong("sleep_start_time_ms", 0L)
        assertTrue("sleep_start_time_ms must be updated to current time when reset within 1.2x min sleep window",
            updatedSleepStartTime >= now)
    }

    @Test
    fun testTimerActivationRecordsTimerStartTimeMsAndPreservesItOnExpiry() {
        preferences.edit()
            .putBoolean("active", true)
            .putInt("duration_minutes", 30)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.startTimer(30, System.currentTimeMillis() + 1800_000L, true)

        assertTrue("timer_start_time_ms should be recorded when timer is active", preferences.contains("timer_start_time_ms"))

        service.handleTurnOff(false)

        assertTrue("timer_start_time_ms should be preserved when timer expires and turns off", preferences.contains("timer_start_time_ms"))
    }

    @Test
    fun testAwakeActionProcessesSessionResetsWakeTimeAndSchedulesNextAlarm() {
        val now = System.currentTimeMillis()
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .putInt("current_wake_hour", 7)
            .putInt("current_wake_minute", 0)
            .putLong("sleep_start_time_ms", now - 4 * 3600_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val awakeIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_AWAKE)
        service.onStartCommand(awakeIntent, 0, 1)

        val (expectedHour, expectedMin) = PreferenceComputations.calculateNextWakeTime(7, 0, 6, 30)
        assertEquals("Current wake hour should set to awake hour", expectedHour, preferences.getInt("current_wake_hour", -1))
        assertEquals("Current wake minute should set to awake minute", expectedMin, preferences.getInt("current_wake_minute", -1))
        assertFalse("sleep_start_time_ms should be cleared", preferences.contains("sleep_start_time_ms"))
        assertTrue("Next daily wake alarm should be scheduled", preferences.contains(MainService.KEY_WAKEUP_LAST_SCHEDULED_MS))
    }

    @Test
    fun testProcessSleepSessionClearsStartTimePreferences() {
        preferences.edit()
            .putLong("sleep_start_time_ms", System.currentTimeMillis() - 3600_000L)
            .putLong("timer_start_time_ms", System.currentTimeMillis() - 3600_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val awakeIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_AWAKE)
        service.onStartCommand(awakeIntent, 0, 1)

        assertFalse(preferences.contains("sleep_start_time_ms"))
        assertFalse(preferences.contains("timer_start_time_ms"))
    }

    @Test
    fun testAwakeActionRegistersSleepAndUpdatesAlarmSchedule() {
        val now = System.currentTimeMillis()
        val sleepStart = now - 8 * 3600_000L
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.add(Calendar.HOUR_OF_DAY, 12)
        val targetHour = cal.get(Calendar.HOUR_OF_DAY)
        val targetMin = cal.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", targetHour)
            .putInt("wake_up_goal_minute", targetMin)
            .putInt("current_wake_hour", targetHour)
            .putInt("current_wake_minute", targetMin)
            .putLong("sleep_start_time_ms", sleepStart)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val awakeIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_AWAKE)
        service.onStartCommand(awakeIntent, 0, 1)

        assertEquals("Current wake hour should set to awake hour", targetHour, preferences.getInt("current_wake_hour", -1))
        assertEquals("Current wake minute should set to awake minute", targetMin, preferences.getInt("current_wake_minute", -1))
        assertEquals("sleep_start_time_ms should be cleared", 0L, preferences.getLong("sleep_start_time_ms", 0L))
    }

    @Test
    fun testOnTimerRescheduledPushesWakeAlarmForwardToSafeguardMinSleep() {
        val now = System.currentTimeMillis()
        val minSleepMin = 450
        val timerDurationMin = 30
        val timerEndsAt = now + 2 * 3600_000L

        val calCurrent = Calendar.getInstance()
        calCurrent.timeInMillis = now + 3600_000L
        val currentHour = calCurrent.get(Calendar.HOUR_OF_DAY)
        val currentMin = calCurrent.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", currentHour)
            .putInt("wake_up_goal_minute", currentMin)
            .putInt("current_wake_hour", currentHour)
            .putInt("current_wake_minute", currentMin)
            .putInt("min_sleep_duration_minutes", minSleepMin)
            .putInt("duration_minutes", timerDurationMin)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.startTimer(timerDurationMin, timerEndsAt, true)

        service.onTimerRescheduled()

        val requiredWakeTimeMs = timerEndsAt + Math.max(0L, (minSleepMin - timerDurationMin) * 60_000L)
        val calRequired = Calendar.getInstance()
        calRequired.timeInMillis = requiredWakeTimeMs

        val expectedPushedHour = calRequired.get(Calendar.HOUR_OF_DAY)
        val expectedPushedMin = calRequired.get(Calendar.MINUTE)

        assertEquals("Current wake hour must be pushed forward to safeguard minimum sleep duration",
            expectedPushedHour, preferences.getInt("current_wake_hour", -1))
        assertEquals("Current wake minute must be pushed forward to safeguard minimum sleep duration",
            expectedPushedMin, preferences.getInt("current_wake_minute", -1))
    }

    @Test
    fun testOnTimerRescheduledDoesNotMoveWakeAlarmEarlier() {
        val now = System.currentTimeMillis()
        val minSleepMin = 450

        val calCurrent = Calendar.getInstance()
        calCurrent.timeInMillis = now + 8 * 3600_000L
        val currentHour = calCurrent.get(Calendar.HOUR_OF_DAY)
        val currentMin = calCurrent.get(Calendar.MINUTE)

        val calGoal = Calendar.getInstance()
        calGoal.timeInMillis = now + (7 * 3600_000L + 30 * 60_000L)
        val goalHour = calGoal.get(Calendar.HOUR_OF_DAY)
        val goalMin = calGoal.get(Calendar.MINUTE)

        val bedtimeMs = now - 10 * 60_000L

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", goalHour)
            .putInt("wake_up_goal_minute", goalMin)
            .putInt("current_wake_hour", currentHour)
            .putInt("current_wake_minute", currentMin)
            .putInt("min_sleep_duration_minutes", minSleepMin)
            .putLong("sleep_start_time_ms", bedtimeMs)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.onTimerRescheduled()

        assertEquals(currentHour, preferences.getInt("current_wake_hour", -1))
        assertEquals(currentMin, preferences.getInt("current_wake_minute", -1))
    }

    @Test
    fun testNotificationActionsInActiveSleepPhaseHasSingleToggleAction() {
        val now = System.currentTimeMillis()
        val calWake = Calendar.getInstance()
        calWake.timeInMillis = now + 6 * 3600_000L
        val wakeHour = calWake.get(Calendar.HOUR_OF_DAY)
        val wakeMin = calWake.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("show_notification", true)
            .putBoolean("active", true)
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", wakeHour)
            .putInt("wake_up_goal_minute", wakeMin)
            .putInt("current_wake_hour", wakeHour)
            .putInt("current_wake_minute", wakeMin)
            .putInt("min_sleep_duration_minutes", 450)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        val notification = shadowNotificationManager.getNotification(1001)
        assertNotNull(notification)

        assertEquals("Notification should feature only 1 action (Disable)", 1, notification.actions.size)
        assertEquals("Disable", notification.actions[0].title.toString())
    }

    @Test
    fun testAwakeActionClearsSession() {
        val sleepStart = System.currentTimeMillis() - 4 * 3600_000L
        preferences.edit()
            .putBoolean("show_notification", true)
            .putBoolean("wake_up_goal_enabled", true)
            .putLong("sleep_start_time_ms", sleepStart)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val awakeIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_AWAKE)
        service.onStartCommand(awakeIntent, 0, 1)

        assertEquals("sleep_start_time_ms should be removed", 0L, preferences.getLong("sleep_start_time_ms", 0L))
    }

    @Test
    fun testNotificationReportsProjectedWakeAlarmTimeWhileTimerIsActive() {
        val now = System.currentTimeMillis()
        val timerEndsAt = now + 30 * 60_000L
        val calWake = Calendar.getInstance()
        calWake.timeInMillis = now + 12 * 3600_000L
        val wakeHour = calWake.get(Calendar.HOUR_OF_DAY)
        val wakeMin = calWake.get(Calendar.MINUTE)
        preferences.edit()
            .putBoolean("active", true)
            .putBoolean("show_notification", true)
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("duration_minutes", 30)
            .putInt("min_sleep_duration_minutes", 450)
            .putInt("wake_up_goal_hour", wakeHour)
            .putInt("wake_up_goal_minute", wakeMin)
            .putInt("current_wake_hour", wakeHour)
            .putInt("current_wake_minute", wakeMin)
            .putLong("timer_ends_at", timerEndsAt)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        val notification = shadowNotificationManager.getNotification(1001)
        assertNotNull(notification)

        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue("Notification while timer active should contain 'Alarm at': $text", text.contains("Alarm at"))
    }

    @Test
    fun testSessionAnchoredMinimumSleepDoesNotPushAlarmWhenSleepDurationSatisfied() {
        val now = System.currentTimeMillis()
        val minSleepMin = 450

        val calCurrent = Calendar.getInstance()
        calCurrent.timeInMillis = now + 12 * 3600_000L
        val currentHour = calCurrent.get(Calendar.HOUR_OF_DAY)
        val currentMin = calCurrent.get(Calendar.MINUTE)

        val sleepStart = calCurrent.timeInMillis - 8 * 3600_000L

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", currentHour)
            .putInt("wake_up_goal_minute", currentMin)
            .putInt("current_wake_hour", currentHour)
            .putInt("current_wake_minute", currentMin)
            .putInt("min_sleep_duration_minutes", minSleepMin)
            .putLong("sleep_start_time_ms", sleepStart)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.onTimerRescheduled()

        assertEquals("Current wake hour should remain unchanged when session-anchored min sleep is satisfied",
            currentHour, preferences.getInt("current_wake_hour", -1))
        assertEquals("Current wake minute should remain unchanged when session-anchored min sleep is satisfied",
            currentMin, preferences.getInt("current_wake_minute", -1))
    }

    @Test
    fun testClickingAwakeSetsCurrentWakeTimeToClickTimeMinus15mWhenLaterThanGoal() {
        val now = System.currentTimeMillis()
        val targetHour = 7
        val targetMin = 0

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", targetHour)
            .putInt("wake_up_goal_minute", targetMin)
            .putInt("current_wake_hour", 12)
            .putInt("current_wake_minute", 0)
            .putLong("sleep_start_time_ms", now - 4 * 3600_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val (expectedHour, expectedMin) = PreferenceComputations.calculateNextWakeTime(12, 0, targetHour, targetMin)

        val awakeIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_AWAKE)
        service.onStartCommand(awakeIntent, 0, 1)

        assertEquals("Current wake hour should converge by elastic step", expectedHour, preferences.getInt("current_wake_hour", -1))
        assertEquals("Current wake minute should converge by elastic step", expectedMin, preferences.getInt("current_wake_minute", -1))
        assertFalse("Ongoing sleep session must be cleared after clicking awake", preferences.contains("sleep_start_time_ms"))

        val scheduledMs = preferences.getLong(MainService.KEY_WAKEUP_LAST_SCHEDULED_MS, 0L)
        assertTrue("Next wake alarm must be rescheduled after clicking awake", scheduledMs > now)
    }

    @Test
    fun testAwakeActionDoesNotResumeMedia() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val audioManagerField = MainService::class.java.getDeclaredField("audioManager")
        audioManagerField.isAccessible = true
        val audioManager = audioManagerField.get(service) as android.media.AudioManager
        val shadowAudioManager = Shadows.shadowOf(audioManager)

        service.onPauseMedia()
        val dispatchedAfterPause = shadowAudioManager.dispatchedMediaKeyEvents.size
        assertEquals("Media pause must dispatch key down and up", 2, dispatchedAfterPause)

        val awakeIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_AWAKE)
        service.onStartCommand(awakeIntent, 0, 1)

        assertEquals("Awake registration must not dispatch media keys that resume playback",
            dispatchedAfterPause, shadowAudioManager.dispatchedMediaKeyEvents.size)
        assertNull("No audio focus may be abandoned by awake registration",
            shadowAudioManager.lastAbandonedAudioFocusRequest)
    }

    @Test
    fun testSnoozeThresholdAutoAwakeResumesMediaWithPlayKey() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val audioManagerField = MainService::class.java.getDeclaredField("audioManager")
        audioManagerField.isAccessible = true
        val audioManager = audioManagerField.get(service) as android.media.AudioManager
        val shadowAudioManager = Shadows.shadowOf(audioManager)

        service.onPauseMedia()
        val dispatchedAfterPause = shadowAudioManager.dispatchedMediaKeyEvents.size
        assertEquals("Media pause must dispatch key down and up", 2, dispatchedAfterPause)

        preferences.edit()
            .putInt(PreferenceKeys.KEY_SNOOZE_COUNT, AppDefaults.MAX_SNOOZE_COUNT - 1)
            .commit()

        val method = MainService::class.java.getDeclaredMethod("snoozeWakeUpAlarmWithThreshold", String::class.java)
        method.isAccessible = true
        method.invoke(service, "test")

        val events = shadowAudioManager.dispatchedMediaKeyEvents
        assertTrue("Auto-awake after max snoozes must dispatch a media play key",
            events.size > dispatchedAfterPause)
        val newEvents = events.drop(dispatchedAfterPause)
        assertTrue("Dispatched events must include a media play key event",
            newEvents.any { it.keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY })
        assertEquals("Media play must dispatch key down and up only",
            2, newEvents.size)
    }


    @Test
    fun testChangingCurrentWakeTimeUpdatesNotificationAndSchedulesAlarmViaWatchEffect() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .putInt("current_wake_hour", 7)
            .putInt("current_wake_minute", 0)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create().get()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)

        val notification1 = shadowNotificationManager.getNotification(1001)
        assertNotNull(notification1)

        preferences.edit()
            .putInt("current_wake_hour", 8)
            .putInt("current_wake_minute", 15)
            .remove("wakeup_last_scheduled_ms")
            .apply()

        val notification2 = shadowNotificationManager.getNotification(1001)
        assertNotNull(notification2)
        val text2 = notification2.extras.getCharSequence(Notification.EXTRA_TEXT).toString()

        val cal815 = Calendar.getInstance()
        cal815.set(Calendar.HOUR_OF_DAY, 8)
        cal815.set(Calendar.MINUTE, 15)
        val expectedTimeStr = android.text.format.DateFormat.getTimeFormat(context).format(cal815.time)
        assertTrue("Notification text should be updated with new wake time ($expectedTimeStr): $text2", text2.contains(expectedTimeStr))

        assertTrue("Next wake alarm timestamp should be updated in preferences", preferences.contains(MainService.KEY_WAKEUP_LAST_SCHEDULED_MS))
    }

    private class FailingForegroundMainService : MainService() {
        override fun startForegroundNotification(id: Int, notification: Notification) {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                throw android.app.ForegroundServiceStartNotAllowedException("Service.startForeground() not allowed due to mAllowStartForeground false")
            } else {
                throw IllegalStateException("Foreground service start not allowed")
            }
        }
    }

    @Test
    fun testShowOrHideNotificationCatchesForegroundServiceStartNotAllowedException() {
        val controller = Robolectric.buildService(FailingForegroundMainService::class.java)
        val service = controller.create().get()

        val showOrHideMethod = MainService::class.java.getDeclaredMethod("showOrHideNotification")
        showOrHideMethod.isAccessible = true

        // Invoking showOrHideNotification on FailingForegroundMainService triggers startForeground which throws ForegroundServiceStartNotAllowedException
        showOrHideMethod.invoke(service)

        val events = EventLogger.getEvents(context)
        val hasLoggedFailure = events.any { it.contains("Failed to start foreground service") }
        assertTrue("EventLogger should record the foreground service start failure", hasLoggedFailure)
    }

    @Test
    fun testOnCreateCatchesForegroundServiceStartNotAllowedException() {
        val controller = Robolectric.buildService(FailingForegroundMainService::class.java)
        // Creating service invokes onCreate() which invokes startForegroundNotification / showOrHideNotification
        val service = controller.create().get()
        assertNotNull("MainService should be created successfully even if startForeground throws exception", service)

        val events = EventLogger.getEvents(context)
        val hasLoggedFailure = events.any { it.contains("Failed to start foreground service") }
        assertTrue("EventLogger should record the foreground service start failure during onCreate", hasLoggedFailure)
    }

    @Test
    fun testGetServicePendingIntentUsesForegroundServiceOnApi26AndAbove() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val turnOffIntentMethod = MainService::class.java.getDeclaredMethod("turnOffIntent")
        turnOffIntentMethod.isAccessible = true
        val pendingIntent = turnOffIntentMethod.invoke(service) as android.app.PendingIntent?

        assertNotNull("PendingIntent should not be null", pendingIntent)
        val shadowPendingIntent = Shadows.shadowOf(pendingIntent)
        assertTrue("PendingIntent should be a foreground service PendingIntent on API 26+", shadowPendingIntent.isForegroundService || shadowPendingIntent.isService)
    }

    @Test
    @Suppress("DEPRECATION")
    fun testNotificationUpdateAlarmScheduledForAwakeWindowStart() {
        val now = System.currentTimeMillis()
        val calWake = Calendar.getInstance()
        calWake.timeInMillis = now + 4 * 3600_000L
        calWake.set(Calendar.SECOND, 0)
        calWake.set(Calendar.MILLISECOND, 0)
        val wakeHour = calWake.get(Calendar.HOUR_OF_DAY)
        val wakeMin = calWake.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean(PreferenceKeys.KEY_ACTIVE, true)
            .putBoolean(PreferenceKeys.KEY_WAKE_UP_GOAL_ENABLED, true)
            .putInt(PreferenceKeys.KEY_WAKE_UP_GOAL_HOUR, wakeHour)
            .putInt(PreferenceKeys.KEY_WAKE_UP_GOAL_MINUTE, wakeMin)
            .putInt(PreferenceKeys.KEY_CURRENT_WAKE_HOUR, wakeHour)
            .putInt(PreferenceKeys.KEY_CURRENT_WAKE_MINUTE, wakeMin)
            .putInt(PreferenceKeys.KEY_MIN_SLEEP_DURATION_MINUTES, 120)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create().get()

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        val scheduledAlarms = shadowAlarmManager.scheduledAlarms
        var foundUpdateAlarm = false
        var updateAlarmTriggerTime = 0L
        for (i in 0 until scheduledAlarms.size) {
            val alarm = scheduledAlarms[i]
            val shadowPendingIntent = Shadows.shadowOf(alarm.operation)
            if (shadowPendingIntent.savedIntent.action == MainService.ACTION_UPDATE_NOTIFICATION) {
                foundUpdateAlarm = true
                updateAlarmTriggerTime = alarm.triggerAtTime
                break
            }
        }
        assertTrue("Notification update alarm with ACTION_UPDATE_NOTIFICATION should be scheduled", foundUpdateAlarm)

        val minSleepMs = 120 * 60_000L
        val expectedAwakeWindowStart = calWake.timeInMillis - (minSleepMs / 2)
        assertEquals("Notification update alarm trigger time should match start of awake window", expectedAwakeWindowStart, updateAlarmTriggerTime)
    }

    @Test
    fun testWakeUpAlarmRequestsAndAbandonsAudioFocus() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 6)
            .putInt("wake_up_goal_minute", 30)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val focusRequestField = MainService::class.java.getDeclaredField("alarmAudioFocusRequest")
        focusRequestField.isAccessible = true

        val triggerIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY)
        service.onStartCommand(triggerIntent, 0, 1)

        val activeFocusRequest = focusRequestField.get(service)
        assertNotNull("alarmAudioFocusRequest must be set when wake alarm triggers and plays sound", activeFocusRequest)

        val receiverField = MainService::class.java.getDeclaredField("volumeReceiver")
        receiverField.isAccessible = true
        val receiver = receiverField.get(service) as android.content.BroadcastReceiver?
        assertNotNull(receiver)
        receiver?.onReceive(service, Intent("android.media.VOLUME_CHANGED_ACTION"))

        val focusRequestAfterSnooze = focusRequestField.get(service)
        assertTrue("alarmAudioFocusRequest must be cleared/abandoned after alarm is snoozed or stopped", focusRequestAfterSnooze == null)
    }

    @Test
    fun testActionUpdateNotificationRefreshesNotificationTitleToAwakePrompt() {
        val now = System.currentTimeMillis()
        val calWake = Calendar.getInstance()
        calWake.timeInMillis = now + 30 * 60_000L
        val wakeHour = calWake.get(Calendar.HOUR_OF_DAY)
        val wakeMin = calWake.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean(PreferenceKeys.KEY_ACTIVE, true)
            .putBoolean(PreferenceKeys.KEY_WAKE_UP_GOAL_ENABLED, true)
            .putInt(PreferenceKeys.KEY_WAKE_UP_GOAL_HOUR, wakeHour)
            .putInt(PreferenceKeys.KEY_WAKE_UP_GOAL_MINUTE, wakeMin)
            .putInt(PreferenceKeys.KEY_CURRENT_WAKE_HOUR, wakeHour)
            .putInt(PreferenceKeys.KEY_CURRENT_WAKE_MINUTE, wakeMin)
            .putInt(PreferenceKeys.KEY_MIN_SLEEP_DURATION_MINUTES, 120)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val updateIntent = Intent(context, MainService::class.java).apply {
            action = MainService.ACTION_UPDATE_NOTIFICATION
        }
        service.onStartCommand(updateIntent, 0, 1)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)
        val notification = shadowNotificationManager.getNotification(1001)

        assertNotNull(notification)
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertEquals("Notification title should stay the app name", context.getString(R.string.app_name), title)
    }

    @Test
    fun testDndInterruptionFilterChangedBroadcastTogglesTimerState() {
        preferences.edit()
            .putBoolean(PreferenceKeys.KEY_AUTO_TIMER_ENABLED, true)
            .putBoolean(PreferenceKeys.KEY_ACTIVE, false)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val checkMethod = MainService::class.java.getDeclaredMethod("checkAndApplyDndAutoTimer")
        checkMethod.isAccessible = true

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(notificationManager)
        val filterMethod = ShadowNotificationManager::class.java.getDeclaredMethod("setInterruptionFilter", Int::class.javaPrimitiveType)
        filterMethod.isAccessible = true

        filterMethod.invoke(shadowNm, NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        checkMethod.invoke(service)
        assertTrue(preferences.getBoolean(PreferenceKeys.KEY_ACTIVE, false))

        filterMethod.invoke(shadowNm, NotificationManager.INTERRUPTION_FILTER_ALL)
        checkMethod.invoke(service)
        assertFalse(preferences.getBoolean(PreferenceKeys.KEY_ACTIVE, true))
    }

    @Test
    fun testInitialStateParamsGetters() {
        val params = MainService.InitialStateParams(
            savedEnabled = true,
            savedDurationMinutes = 45,
            savedEndsAt = 100000L,
            initialVolume = 12,
            musicActive = true
        )
        assertTrue(params.savedEnabled)
        assertEquals(45, params.savedDurationMinutes)
        assertEquals(100000L, params.savedEndsAt)
        assertEquals(12, params.initialVolume)
        assertTrue(params.musicActive)
    }

    @Test
    fun testDndReceiverOnReceiveDirectly() {
        preferences.edit().putBoolean(PreferenceKeys.KEY_AUTO_TIMER_ENABLED, true).commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val dndReceiverField = MainService::class.java.getDeclaredField("dndReceiver")
        dndReceiverField.isAccessible = true
        val receiver = dndReceiverField.get(service) as android.content.BroadcastReceiver?
        assertNotNull(receiver)

        val dndIntent = Intent(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        receiver?.onReceive(service, dndIntent)

        val unrelatedIntent = Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED)
        receiver?.onReceive(service, unrelatedIntent)
    }

    @Test
    fun testCalculateFallbackSleepStartTimeDirectly() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val method = MainService::class.java.getDeclaredMethod(
            "calculateFallbackSleepStartTime",
            SharedPreferences::class.java,
            Long::class.javaPrimitiveType
        )
        method.isAccessible = true

        val now = System.currentTimeMillis()
        val wakeTime = now + 8 * 3600_000L

        // Case 1: wake alarm enabled & valid window
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("min_sleep_duration_minutes", 450)
            .commit()

        val res1 = method.invoke(service, preferences, wakeTime) as Long
        assertEquals(wakeTime - 450 * 60_000L, res1)

        // Case 2: wake alarm disabled
        preferences.edit().putBoolean("wake_up_goal_enabled", false).commit()
        val res2 = method.invoke(service, preferences, wakeTime) as Long
        assertEquals(0L, res2)
    }

    @Test
    fun testServiceOnDestroyCleansUpReceiversAndState() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        assertNotNull(service)

        controller.destroy()
    }

    @Test
    fun testProcessSleepSessionAndMediaPauseHelpers() {
        preferences.edit()
            .putBoolean(PreferenceKeys.KEY_HEALTH_CONNECT_ENABLED, true)
            .putLong(PreferenceKeys.KEY_SLEEP_START_TIME_MS, System.currentTimeMillis() - 3600_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val processMethod = MainService::class.java.getDeclaredMethod("processSleepSession")
        processMethod.isAccessible = true
        processMethod.invoke(service)

        val pauseMethod = MainService::class.java.getDeclaredMethod("pauseMediaViaMediaSession")
        pauseMethod.isAccessible = true
        pauseMethod.invoke(service)
    }

    @Test
    fun testAlarmAndRingtoneHelpersDirectly() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val tryRingtone = MainService::class.java.getDeclaredMethod("tryPlayRingtoneAlarm")
        tryRingtone.isAccessible = true
        tryRingtone.invoke(service)

        val stopSound = MainService::class.java.getDeclaredMethod("stopWakeUpAlarmSound")
        stopSound.isAccessible = true
        stopSound.invoke(service)

        val cancelSnooze = MainService::class.java.getDeclaredMethod("cancelSnoozeAlarm")
        cancelSnooze.isAccessible = true
        cancelSnooze.invoke(service)

        val dismissAlarm = MainService::class.java.getDeclaredMethod("dismissAutoSleepAlarm")
        dismissAlarm.isAccessible = true
        dismissAlarm.invoke(service)
    }

    @Test
    fun testAudioPlaybackCallbackDirectly() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val callbackField = MainService::class.java.getDeclaredField("audioPlaybackCallback")
        callbackField.isAccessible = true
        val callback = callbackField.get(service) as android.media.AudioManager.AudioPlaybackCallback?
        assertNotNull(callback)

        callback?.onPlaybackConfigChanged(emptyList())
    }

    @Test
    fun testThirdSnoozeTriggersAwakeAction() {
        preferences.edit()
            .putBoolean("show_notification", true)
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", 7)
            .putInt("wake_up_goal_minute", 0)
            .putInt("current_wake_hour", 12)
            .putInt("current_wake_minute", 0)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val triggerIntent = Intent(context, MainService::class.java)
            .setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY)

        val receiverField = MainService::class.java.getDeclaredField("volumeReceiver")
        receiverField.isAccessible = true

        val volumeKeyIntent = Intent("android.media.VOLUME_CHANGED_ACTION")

        // 1st Snooze
        service.onStartCommand(triggerIntent, 0, 1)
        var receiver = receiverField.get(service) as android.content.BroadcastReceiver?
        assertNotNull(receiver)
        receiver?.onReceive(service, volumeKeyIntent)
        assertEquals(1, preferences.getInt("snooze_count", 0))
        assertTrue(preferences.getBoolean("is_wakeup_alarm_snoozed", false))

        // 2nd Snooze
        service.onStartCommand(triggerIntent, 0, 1)
        receiver = receiverField.get(service) as android.content.BroadcastReceiver?
        assertNotNull(receiver)
        receiver?.onReceive(service, volumeKeyIntent)
        assertEquals(2, preferences.getInt("snooze_count", 0))
        assertTrue(preferences.getBoolean("is_wakeup_alarm_snoozed", false))

        // 3rd Snooze -> Triggers Awake
        service.onStartCommand(triggerIntent, 0, 1)
        receiver = receiverField.get(service) as android.content.BroadcastReceiver?
        assertNotNull(receiver)
        receiver?.onReceive(service, volumeKeyIntent)

        // After 3rd snooze, user is considered awake:
        // is_wakeup_alarm_snoozed is false, snooze_count is cleared, last_awake_time_ms is set
        assertFalse("Alarm should no longer be snoozed on 3rd snooze", preferences.getBoolean("is_wakeup_alarm_snoozed", false))
        assertEquals("Snooze count should be cleared after awake", 0, preferences.getInt("snooze_count", 0))
        assertTrue("last_awake_time_ms should be recorded", preferences.getLong("last_awake_time_ms", 0L) > 0L)
        // Verify current wake time converged by 30 minutes (from 12:00 toward 07:00 -> 11:30)
        assertEquals(11, preferences.getInt("current_wake_hour", -1))
        assertEquals(30, preferences.getInt("current_wake_minute", -1))
    }

    @Test
    fun testOnScheduleAlarmRegistersExactAlarmWhenPermissionGranted() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)

        val triggerAt = System.currentTimeMillis() + 5 * 60_000L
        service.onScheduleAlarm(triggerAt)

        val alarms = shadowAlarmManager.scheduledAlarms
        assertEquals("Timer expiry alarm must be scheduled", 1, alarms.size)
        assertEquals(AlarmManager.RTC_WAKEUP, alarms[0].getType())
        assertEquals("Alarm must fire at the requested trigger time", triggerAt, alarms[0].getTriggerAtMs())
        assertEquals("With exact alarm permission the alarm must be exact", 0L, alarms[0].getWindowLengthMs())
    }

    @Test
    fun testOnScheduleAlarmFallsBackToAllowWhileIdleWithoutExactPermission() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        val triggerAt = System.currentTimeMillis() + 5 * 60_000L
        service.onScheduleAlarm(triggerAt)

        val alarms = shadowAlarmManager.scheduledAlarms
        assertEquals("Fallback alarm must still be scheduled when exact permission is missing", 1, alarms.size)
        assertEquals(triggerAt, alarms[0].getTriggerAtMs())
        assertTrue("Fallback alarm must allow while idle", alarms[0].isAllowWhileIdle())
        assertTrue("Fallback alarm must not be exact", alarms[0].getWindowLengthMs() != 0L)
    }

    @Test
    fun testOnCancelAlarmRemovesScheduledTimerAlarm() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        service.onScheduleAlarm(System.currentTimeMillis() + 5 * 60_000L)
        assertEquals(1, shadowAlarmManager.scheduledAlarms.size)

        service.onCancelAlarm()

        assertEquals("Cancelling the timer must remove the scheduled AlarmManager alarm",
            0, shadowAlarmManager.scheduledAlarms.size)
    }

    @Test
    fun testSnoozeWakeUpAlarmSchedulesAlarmClock() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        val before = System.currentTimeMillis()
        val snoozeMethod = MainService::class.java.getDeclaredMethod("snoozeWakeUpAlarm")
        snoozeMethod.isAccessible = true
        snoozeMethod.invoke(service)

        val alarms = shadowAlarmManager.scheduledAlarms
        assertEquals("Snoozing must register a new alarm with AlarmManager", 1, alarms.size)
        val clockInfo = alarms[0].getAlarmClockInfo()
            ?: throw AssertionError("Snooze must use an AlarmClock alarm so it re-rings")
        val expectedTrigger = before + AppDefaults.SNOOZE_DURATION_MS
        assertTrue("Snooze alarm must fire one snooze duration later",
            Math.abs(clockInfo.getTriggerTime() - expectedTrigger) < 60_000L)
        assertEquals("Snoozed-until preference must match the registered alarm",
            clockInfo.getTriggerTime(), preferences.getLong(PreferenceKeys.KEY_WAKEUP_ALARM_SNOOZED_UNTIL_MS, 0L))
    }

    @Test
    fun testWakeUpAlarmExpiryClearsSnoozeCountWhenNotSnoozed() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt(PreferenceKeys.KEY_SNOOZE_COUNT, 2)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.onStartCommand(
            Intent(context, MainService::class.java).setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY), 0, 1)

        assertFalse("Snooze count must reset when the alarm rings fresh",
            preferences.contains(PreferenceKeys.KEY_SNOOZE_COUNT))
    }

    @Test
    fun testWakeUpAlarmExpiryKeepsSnoozeCountWhileSnoozed() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putBoolean(PreferenceKeys.KEY_WAKEUP_ALARM_SNOOZED, true)
            .putInt(PreferenceKeys.KEY_SNOOZE_COUNT, 2)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.onStartCommand(
            Intent(context, MainService::class.java).setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY), 0, 1)

        assertEquals("Snooze count must be kept while the alarm is snoozed",
            2, preferences.getInt(PreferenceKeys.KEY_SNOOZE_COUNT, -1))
    }

    @Test
    fun testOnTimerRescheduledSleepAnchoredSafeguardPushesWakeAlarm() {
        val now = System.currentTimeMillis()
        val minSleepMin = 120
        val timerDurationMin = 20
        val sleepStartMs = now - 10 * 60_000L

        val calCurrent = Calendar.getInstance()
        calCurrent.timeInMillis = now + 30 * 60_000L
        val currentHour = calCurrent.get(Calendar.HOUR_OF_DAY)
        val currentMin = calCurrent.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", currentHour)
            .putInt("wake_up_goal_minute", currentMin)
            .putInt("current_wake_hour", currentHour)
            .putInt("current_wake_minute", currentMin)
            .putInt("min_sleep_duration_minutes", minSleepMin)
            .putInt("duration_minutes", timerDurationMin)
            .putLong("sleep_start_time_ms", sleepStartMs)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.onTimerRescheduled()

        val requiredWakeTimeMs = sleepStartMs + Math.max(0L, (minSleepMin - timerDurationMin) * 60_000L)
        val calRequired = Calendar.getInstance()
        calRequired.timeInMillis = requiredWakeTimeMs

        assertEquals("Sleep-anchored safeguard must push the wake alarm to sleep start plus required offset",
            calRequired.get(Calendar.HOUR_OF_DAY), preferences.getInt("current_wake_hour", -1))
        assertEquals(calRequired.get(Calendar.MINUTE), preferences.getInt("current_wake_minute", -1))
    }

    @Test
    fun testSafeguardDoesNotPushWhenRequiredTimeEqualsCurrentAlarm() {
        val now = System.currentTimeMillis()
        val timerDurationMin = 30

        val calCurrent = Calendar.getInstance()
        calCurrent.timeInMillis = now + 25 * 60_000L
        calCurrent.set(Calendar.SECOND, 0)
        calCurrent.set(Calendar.MILLISECOND, 0)
        val timerEndsAt = calCurrent.timeInMillis
        val currentHour = calCurrent.get(Calendar.HOUR_OF_DAY)
        val currentMin = calCurrent.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", currentHour)
            .putInt("wake_up_goal_minute", currentMin)
            .putInt("current_wake_hour", currentHour)
            .putInt("current_wake_minute", currentMin)
            .putInt("min_sleep_duration_minutes", timerDurationMin)
            .putInt("duration_minutes", timerDurationMin)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val loggedLines = mutableListOf<String>()
        EventLogger.setListener { line -> loggedLines.add(line) }
        try {
            service.startTimer(timerDurationMin, timerEndsAt, true)
            service.onTimerRescheduled()
        } finally {
            EventLogger.setListener(null)
        }

        assertTrue("Safeguard must not push the wake alarm when the required wake time equals the alarm",
            loggedLines.none { it.contains("Pushed wake alarm forward") })
        assertEquals(currentHour, preferences.getInt("current_wake_hour", -1))
        assertEquals(currentMin, preferences.getInt("current_wake_minute", -1))
    }

    @Test
    fun testSafeguardTreatsFourteenHourOldSleepStartAsStale() {
        val now = System.currentTimeMillis()

        val calCurrent = Calendar.getInstance()
        calCurrent.timeInMillis = now + 30 * 60_000L
        val currentHour = calCurrent.get(Calendar.HOUR_OF_DAY)
        val currentMin = calCurrent.get(Calendar.MINUTE)

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("wake_up_goal_hour", currentHour)
            .putInt("wake_up_goal_minute", currentMin)
            .putInt("current_wake_hour", currentHour)
            .putInt("current_wake_minute", currentMin)
            .putInt("min_sleep_duration_minutes", 120)
            .putInt("duration_minutes", 20)
            .putLong("sleep_start_time_ms", now - 14 * 3600_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val safeguardMethod = MainService::class.java.getDeclaredMethod(
            "applyMinSleepSafeguardOnTimerReschedule", SharedPreferences::class.java, Long::class.javaPrimitiveType)
        safeguardMethod.isAccessible = true
        safeguardMethod.invoke(service, preferences, now)

        val expectedMs = now + 120 * 60_000L
        val calExpected = Calendar.getInstance()
        calExpected.timeInMillis = expectedMs

        assertEquals("A 14h-old sleep start must be treated as stale and fall back to now plus min sleep",
            calExpected.get(Calendar.HOUR_OF_DAY), preferences.getInt("current_wake_hour", -1))
        assertEquals(calExpected.get(Calendar.MINUTE), preferences.getInt("current_wake_minute", -1))
    }

    @Test
    fun testShouldRecordSleepStartBoundaryConditions() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val method = MainService::class.java.getDeclaredMethod(
            "shouldRecordSleepStart",
            Long::class.javaPrimitiveType, Long::class.javaPrimitiveType,
            Long::class.javaPrimitiveType, Long::class.javaPrimitiveType)
        method.isAccessible = true

        val now = 1_000_000_000_000L
        val alarm = now + 20 * 60_000L
        val window = 36 * 60_000L

        assertTrue("No session yet must record a sleep start",
            method.invoke(service, now, 0L, alarm, window) as Boolean)
        assertTrue("A session of exactly 14 hours must be treated as stale and re-recorded",
            method.invoke(service, now, now - 14 * 3600_000L, alarm, window) as Boolean)
        assertFalse("A fresh session must not be overwritten",
            method.invoke(service, now, now - 30 * 60_000L, alarm, window) as Boolean)
        assertTrue("The window start is inclusive",
            method.invoke(service, alarm - window, 0L, alarm, window) as Boolean)
        assertTrue("Recording at exactly the alarm time is allowed",
            method.invoke(service, alarm, 0L, alarm, window) as Boolean)
        assertFalse("Before the window no sleep start may be recorded",
            method.invoke(service, alarm - window - 1L, 0L, alarm, window) as Boolean)
        assertFalse("After the alarm time no sleep start may be recorded",
            method.invoke(service, alarm + 1L, 0L, alarm, window) as Boolean)
    }

    @Test
    fun testProcessSleepSessionWritesHealthConnectAtMinimumDurationBoundary() {
        val now = System.currentTimeMillis()
        preferences.edit()
            .putBoolean(PreferenceKeys.KEY_HEALTH_CONNECT_ENABLED, true)
            .putInt(PreferenceKeys.KEY_HC_MIN_DURATION_MINUTES, 30)
            .putLong(PreferenceKeys.KEY_SLEEP_START_TIME_MS, now - 30 * 60_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val loggedLines = mutableListOf<String>()
        EventLogger.setListener { line -> loggedLines.add(line) }
        HealthConnectManager.setClientForTesting(null, false)
        try {
            service.onStartCommand(Intent(context, MainService::class.java).setAction(MainService.ACTION_AWAKE), 0, 1)
        } finally {
            HealthConnectManager.setClientForTesting(null, null)
            EventLogger.setListener(null)
        }

        assertTrue("A session of exactly the minimum duration must be handed to Health Connect",
            loggedLines.any { it.contains("Health Connect:") })
    }

    @Test
    fun testProcessSleepSessionSkipsHealthConnectBelowMinimumDuration() {
        val now = System.currentTimeMillis()
        preferences.edit()
            .putBoolean(PreferenceKeys.KEY_HEALTH_CONNECT_ENABLED, true)
            .putInt(PreferenceKeys.KEY_HC_MIN_DURATION_MINUTES, 30)
            .putLong(PreferenceKeys.KEY_SLEEP_START_TIME_MS, now - 29 * 60_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val loggedLines = mutableListOf<String>()
        EventLogger.setListener { line -> loggedLines.add(line) }
        HealthConnectManager.setClientForTesting(null, false)
        try {
            service.onStartCommand(Intent(context, MainService::class.java).setAction(MainService.ACTION_AWAKE), 0, 1)
        } finally {
            HealthConnectManager.setClientForTesting(null, null)
            EventLogger.setListener(null)
        }

        assertTrue("A session below the minimum duration must not reach Health Connect",
            loggedLines.none { it.contains("Health Connect:") })
    }

    @Test
    fun testProcessSleepSessionSkipsHealthConnectForStaleSession() {
        val now = System.currentTimeMillis()
        preferences.edit()
            .putBoolean(PreferenceKeys.KEY_HEALTH_CONNECT_ENABLED, true)
            .putLong(PreferenceKeys.KEY_SLEEP_START_TIME_MS, now - 14 * 3600_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val loggedLines = mutableListOf<String>()
        EventLogger.setListener { line -> loggedLines.add(line) }
        HealthConnectManager.setClientForTesting(null, false)
        try {
            service.onStartCommand(Intent(context, MainService::class.java).setAction(MainService.ACTION_AWAKE), 0, 1)
        } finally {
            HealthConnectManager.setClientForTesting(null, null)
            EventLogger.setListener(null)
        }

        assertTrue("A session spanning the full 14h window must not be recorded",
            loggedLines.none { it.contains("Health Connect:") })
    }

    @Test
    fun testCalculateSleepSessionStartTimePrefersTimerAndRejectsStaleWindows() {
        val now = System.currentTimeMillis()
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", false)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val method = MainService::class.java.getDeclaredMethod(
            "calculateSleepSessionStartTime", SharedPreferences::class.java, Long::class.javaPrimitiveType)
        method.isAccessible = true

        val bothValid = preferences
        bothValid.edit()
            .putLong("timer_start_time_ms", now - 60 * 60_000L)
            .putLong("sleep_start_time_ms", now - 30 * 60_000L)
            .commit()
        assertEquals("A valid timer start must win over the sleep start",
            now - 60 * 60_000L, method.invoke(service, bothValid, now) as Long)

        val timerStale = preferences
        timerStale.edit()
            .putLong("timer_start_time_ms", now - 15 * 3600_000L)
            .putLong("sleep_start_time_ms", now - 30 * 60_000L)
            .commit()
        assertEquals("A stale timer start must fall back to the valid sleep start",
            now - 30 * 60_000L, method.invoke(service, timerStale, now) as Long)

        val bothStale = preferences
        bothStale.edit()
            .putLong("timer_start_time_ms", now - 15 * 3600_000L)
            .putLong("sleep_start_time_ms", now - 15 * 3600_000L)
            .commit()
        assertEquals("Stale windows must fall back to zero when the wake alarm is disabled",
            0L, method.invoke(service, bothStale, now) as Long)
    }

    @Test
    fun testFadeOutReachesSilenceInExactlyTotalFadeSteps() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val audioManagerField = MainService::class.java.getDeclaredField("audioManager")
        audioManagerField.isAccessible = true
        val audioManager = audioManagerField.get(service) as android.media.AudioManager
        audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 10, 0)

        service.beginFadeOut(10)

        val runFadeStepMethod = MainService::class.java.getDeclaredMethod(
            "runFadeStep", Int::class.javaPrimitiveType)
        runFadeStepMethod.isAccessible = true

        var steps = 0
        var previousVolume = 10
        while (true) {
            val continues = runFadeStepMethod.invoke(service, service.lastObservedVolume) as Boolean
            steps++
            val volume = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            assertTrue("Fade volume must never increase", volume <= previousVolume)
            previousVolume = volume
            if (!continues) break
            assertTrue("Fade must finish within TOTAL_FADE_STEPS steps",
                steps <= AppDefaults.TOTAL_FADE_STEPS)
        }

        assertEquals("Fade must take exactly TOTAL_FADE_STEPS steps",
            AppDefaults.TOTAL_FADE_STEPS, steps)
        assertEquals("Fade must end at silence", 0,
            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
    }

    @Test
    fun testRunFadeStepReturnsFalseWhenNotFading() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val audioManagerField = MainService::class.java.getDeclaredField("audioManager")
        audioManagerField.isAccessible = true
        val audioManager = audioManagerField.get(service) as android.media.AudioManager
        audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 5, 0)

        val runFadeStepMethod = MainService::class.java.getDeclaredMethod(
            "runFadeStep", Int::class.javaPrimitiveType)
        runFadeStepMethod.isAccessible = true

        val continues = runFadeStepMethod.invoke(service, 5) as Boolean

        assertFalse("A fade step outside the FADING state must not continue the fade", continues)
        assertEquals("A stray fade step must not touch the stream volume", 5,
            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
    }

    @Test
    fun testRunFadeStepCancelsFadeWhenVolumeChangedExternally() {
        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        val audioManagerField = MainService::class.java.getDeclaredField("audioManager")
        audioManagerField.isAccessible = true
        val audioManager = audioManagerField.get(service) as android.media.AudioManager
        audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 10, 0)

        service.beginFadeOut(10)

        val runFadeStepMethod = MainService::class.java.getDeclaredMethod(
            "runFadeStep", Int::class.javaPrimitiveType)
        runFadeStepMethod.isAccessible = true

        val continues = runFadeStepMethod.invoke(service, 9) as Boolean

        assertFalse("An externally changed volume must cancel the fade", continues)
        assertFalse("The fade must be cancelled", service.isFading)
        assertEquals("The pre-fade volume must be restored on cancel", 10,
            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
    }

    @Test
    fun testOnDestroyStopsPhoneFlipDetector() {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
        Shadows.shadowOf(sensorManager)
            .addSensor(SensorBuilder.newBuilder().setType(Sensor.TYPE_ACCELEROMETER).build())

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        assertNotNull(service.phoneFlipDetector)

        service.beginFadeOut(5)
        val detector = service.phoneFlipDetector!!
        val registeredField = PhoneFlipDetector::class.java.getDeclaredField("isRegistered")
        registeredField.isAccessible = true
        assertTrue("Fading state must register the flip detector",
            registeredField.getBoolean(detector))

        controller.destroy()

        assertFalse("Destroying the service must stop the flip detector",
            registeredField.getBoolean(detector))
    }

    @Test
    @Suppress("DEPRECATION")
    fun testServiceCreationSchedulesWakeUpGoalAlarmClock() {
        val now = System.currentTimeMillis()
        val calCurrent = Calendar.getInstance()
        calCurrent.timeInMillis = now
        calCurrent.set(Calendar.HOUR_OF_DAY, 12)
        calCurrent.set(Calendar.MINUTE, 0)
        calCurrent.set(Calendar.SECOND, 0)
        calCurrent.set(Calendar.MILLISECOND, 0)
        if (calCurrent.timeInMillis <= now) {
            calCurrent.add(Calendar.DAY_OF_YEAR, 1)
        }
        val expectedTrigger = calCurrent.timeInMillis

        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .putInt("current_wake_hour", 12)
            .putInt("current_wake_minute", 0)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        controller.create()

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        val clockAlarms = shadowAlarmManager.scheduledAlarms
            .filter { alarm -> alarm.getAlarmClockInfo() != null }
        assertEquals("Enabling the wake-up goal must register exactly one alarm-clock alarm",
            1, clockAlarms.size)
        val clockInfo = clockAlarms[0].getAlarmClockInfo()!!
        assertEquals("The wake-up alarm must fire at the computed current wake time",
            expectedTrigger, clockInfo.getTriggerTime())
        assertEquals("The registered wake-up alarm must target the expiry action",
            MainService.ACTION_WAKEUP_ALARM_EXPIRY,
            Shadows.shadowOf(clockAlarms[0].operation).savedIntent.action)
        assertEquals("The scheduled time must be persisted as the last scheduled wake alarm",
            expectedTrigger, preferences.getLong(MainService.KEY_WAKEUP_LAST_SCHEDULED_MS, 0L))
    }

    @Test
    fun testOnDestroyUnregistersReceiversAndClearsRingingState() {
        preferences.edit()
            .putBoolean("wake_up_goal_enabled", true)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()

        service.onStartCommand(
            Intent(context, MainService::class.java).setAction(MainService.ACTION_WAKEUP_ALARM_EXPIRY), 0, 1)

        assertTrue("Ringing the alarm must mark the ringing preference",
            preferences.getBoolean(PreferenceKeys.KEY_WAKEUP_ALARM_RINGING, false))

        val application = context.applicationContext as android.app.Application
        val volumeAction = "android.media.VOLUME_CHANGED_ACTION"
        val dndAction = NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED
        assertTrue("Ringing must register the volume observer",
            Shadows.shadowOf(application).registeredReceivers.any { it.intentFilter.hasAction(volumeAction) })
        assertTrue("Creation must register the DND receiver",
            Shadows.shadowOf(application).registeredReceivers.any { it.intentFilter.hasAction(dndAction) })

        val audioCallbackField = MainService::class.java.getDeclaredField("audioPlaybackCallback")
        audioCallbackField.isAccessible = true
        val ringingField = MainService::class.java.getDeclaredField("isWakeUpAlarmRinging")
        ringingField.isAccessible = true
        val preferenceManagerField = MainService::class.java.getDeclaredField("preferenceManager")
        preferenceManagerField.isAccessible = true
        val preferenceManager = preferenceManagerField.get(service) as PreferenceManager

        controller.destroy()

        assertFalse("Destroying must unregister the volume observer",
            Shadows.shadowOf(application).registeredReceivers.any { it.intentFilter.hasAction(volumeAction) })
        assertFalse("Destroying must unregister the DND receiver",
            Shadows.shadowOf(application).registeredReceivers.any { it.intentFilter.hasAction(dndAction) })
        assertNull("Destroying must unregister the audio playback callback",
            audioCallbackField.get(service))
        assertFalse("Destroying must reset the ringing flag",
            ringingField.get(service) as Boolean)
        assertFalse("Destroying must clear the ringing preference",
            preferences.contains(PreferenceKeys.KEY_WAKEUP_ALARM_RINGING))
        assertFalse("Destroying must clear the snoozed preference",
            preferences.contains(PreferenceKeys.KEY_WAKEUP_ALARM_SNOOZED))
        assertTrue("Destroying must shut down the preference manager listeners",
            preferenceManager.keyListeners.isEmpty())
        assertTrue("Destroying must dispose the preference manager effects",
            preferenceManager.activeEffects.isEmpty())
    }

    @Test
    fun testOnDestroyCancelsPendingFadeSteps() {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 10, 0)

        preferences.edit()
            .putBoolean("active", true)
            .putInt("duration_minutes", 10)
            .putLong("timer_ends_at", System.currentTimeMillis() + 1_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        assertNotNull(service)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(2_500L))

        val volumeAfterFadeStart = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        assertTrue("The fade must have started and lowered the volume", volumeAfterFadeStart < 10)

        controller.destroy()

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60_000L))

        assertEquals("Destroying the service must cancel pending fade steps",
            volumeAfterFadeStart,
            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
    }

    @Test
    fun testServiceCreationWithExpiredTimerStartsFadeOut() {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 10, 0)

        preferences.edit()
            .putBoolean("active", true)
            .putInt("duration_minutes", 10)
            .putLong("timer_ends_at", System.currentTimeMillis() - 1_000L)
            .commit()

        val controller = Robolectric.buildService(MainService::class.java)
        val service = controller.create().get()
        assertNotNull(service)

        assertTrue("A timer that expired while the service was down must enter the fade immediately",
            service.isFading)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(2_500L))

        val volumeAfterFadeStart = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        assertTrue("A timer that expired while the service was down must still fade out",
            volumeAfterFadeStart < 10)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60_000L))

        assertFalse("The create-time expiry fade must complete", service.isFading)
        assertEquals("The timer must return to WAITING after the create-time expiry fade completes",
            MainService.State.WAITING, service.state)
        assertEquals("After pausing media the pre-fade volume must be restored",
            10, audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))

        controller.destroy()
    }
}

---
title: Evaluate removing the wake-up alarm wake lock
status: open
priority: 3
issue-type: task
created-at: "2026-12-04T23:13:53.181634+00:00"
---

Research into how the wake lock is used and whether the app can work without it.

## Current usage

- Permission `android.permission.WAKE_LOCK` is declared in `app/src/main/AndroidManifest.xml:10`.
- A single screen wake lock is created in `MainService.acquireWakeLock()` (`MainService.kt:1339`): `FULL_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP | ON_AFTER_RELEASE`, tag `AutoSleepDroid:WakeAlarmLock`, 30 s timeout (`WAKE_LOCK_TIMEOUT_MS`, `MainService.kt:39`).
- Acquired only when the wake-up alarm fires (`handleWakeUpAlarmExpiryAction`, `MainService.kt:675`); released on snooze (`MainService.kt:1451`), in `stopAndResetWakeAlarm` (`MainService.kt:1663`), and in `onDestroy`.
- Purpose (README.md:55): turn the display on when the alarm rings so physical volume buttons can snooze immediately without pressing the power button first. Snooze detection is a runtime-registered receiver for `android.media.VOLUME_CHANGED_ACTION` (`MainService.kt:588-604`), which only fires while the service process receives broadcasts; with the screen off, volume presses often do nothing on stock Android.

## Findings

- `FULL_WAKE_LOCK` is deprecated since API 13. The modern replacement for turning the screen on is an Activity with `setShowWhenLocked(true)` / `setTurnScreenOn(true)` (API 27+, minSdk is 26 so a fallback is needed) or a full-screen-intent notification (`USE_FULL_SCREEN_INTENT`).
- The alarm is already scheduled with `AlarmManager.setAlarmClock` / `setExactAndAllowWhileIdle(RTC_WAKEUP)` (`MainService.kt:823-829`, `998`, `1425`); the system holds its own wake lock to deliver those, so CPU availability does not depend on the app's wake lock.
- A dedicated alarm Activity would also improve UX when the alarm goes off: today the screen turns on to the lock/home screen with only a low-importance notification; an activity could show snooze/dismiss controls and tie screen-on to its lifecycle instead of a fixed 30 s timeout.
- Keeping the wake lock is low cost: `WAKE_LOCK` is a normal install-time permission with no runtime prompt.

## Removal options

1. **Alarm Activity with `setTurnScreenOn`/`setShowWhenLocked`** launched via a full-screen-intent notification when the alarm fires. Removes the explicit wake lock and possibly the `WAKE_LOCK` permission. Risks: full-screen intents can be blocked by OEMs or denied by users on Android 14+; background-activity-launch restrictions make the notification route mandatory from a service.
2. **Keep the wake lock, drop deprecated flags**: no true non-Activity alternative exists for turning the screen on from a service; `ACQUIRE_CAUSES_WAKEUP` is still the service-side mechanism.
3. **Remove the wake lock entirely**: alarm still rings and volume snooze still works if the user presses volume after the screen wakes by other means, but the guaranteed immediate-screen-on behavior is lost.

### Questions for @bas080
- Option 1 (alarm Activity + full-screen intent, removes the wake lock and adds visible snooze/dismiss UI) matches the goal of improving alarm UX. Should this be moved to implement?
- If Option 1 is chosen, should the `WAKE_LOCK` permission be dropped from the manifest at the same time, or kept until the Activity path is verified on physical devices?

### Decisions from @bas080
- Option 3 chosen: volume snooze is not required to work while the screen is locked; the user can unlock to use volume, and phone flip remains a wake-lock-free snooze path. Wake lock permission and code removed.
- Implemented 2026-11-20 on branch vibe/remove-wake-lock-6c9c75. Pending physical-device verification of the alarm-ringing behavior.

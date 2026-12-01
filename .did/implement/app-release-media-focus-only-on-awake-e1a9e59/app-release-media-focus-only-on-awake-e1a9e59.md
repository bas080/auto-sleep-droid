---
title: Release media pause focus only when the user registers awake
status: open
priority: 2
issue-type: task
created-at: "2026-12-01T08:40:00.000000+00:00"
---

Reported by @bas080: audio starts playing well before the wake-up alarm (and before snoozed alarms re-ring).

## Root cause

`handleOffStateTransition()` (MainService.kt) called `abandonMediaPauseFocus()`. The sleep timer transitions to OFF automatically in the early morning via `checkAndApplyDndAutoTimer()` ("DND inactive: turning OFF sleep timer", seen at 06:15 in the real-night log of `.did/implement/app-guard-playback-listener-6f8b31a2`). Abandoning the transient USAGE_MEDIA focus captured at the nightly pause hands AUDIOFOCUS_GAIN back to paused players, which resume - audio plays well before the alarm rings.

The release-on-every-turn-off behavior was added in `.did/implement/app-fix-logs-media-focus-sleep-start-c5fcfef2` (change 2) and contradicts the design in `.did/implement/app-release-media-pause-focus-53f9f540`: paused media resumes only when the user registers awake.

## Intended behavior (confirmed by @bas080)

- Paused media resumes only when awake is registered (`handleAwakeAction`: "I'm Awake" notification click, notification tap while ringing/snoozed, or the 3-snoozes threshold).
- Awake registration is also when the sleep session is written to Health Connect (`processSleepSession()`); that part was already correct.

## Changes

- Removed `abandonMediaPauseFocus()` from `handleOffStateTransition()`; `handleAwakeAction()` remains the only release point.
- Renamed/repurposed `testTurningTimerOffReleasesMediaPauseFocus` into `testTurningTimerOffKeepsMediaPauseFocusHeld`: turn-off must not abandon the focus and the request must stay tracked.
- Manual updated: paused media resumes only when awake is registered.

## Verification

- Local JDK unavailable; `./gradlew :app:testDebugUnitTest :app:detekt` to be verified by CI ("Test, Build & Publish APK").
- Device check pending: with auto-DND enabled, DND ending in the morning must not resume audio before the alarm; audio resumes only after "I'm Awake".

## Follow-up: 12/1 night log analysis (log from build without this fix)

- 01:49:25 restore -> WAITING; the 02:09:26 alarm trigger equals 01:49:25 + 20 min re-arm, so audio was active again between the pause and the re-arm: the player app restarted audio while the media pause focus was still held (or ignored the focus loss entirely).
- Same pattern after 02:11:37: music was active until 02:33:15 ("Music playback stopped"). The app correctly re-armed 20-minute timers on each WAITING + music-active detection.
- 06:15:02 DND ended -> timer OFF -> premature focus release (the bug above). After that the app held no brake on the player at all.
- Audio at ~10:40 was NOT started by this app: with the timer OFF the service performs no audio actions and its playback listener is torn down (guard fix 05eb8b6). The 10:40 trigger came from the player/OS side (user interaction, Bluetooth/headphone connect auto-resume, or the player's own deferred resume after being handed focus back at 06:15). The 06:15 release is what removed the only protection.

## Logging improvements (same change set)

- `pauseMediaViaAudioFocus()` now logs when the transient media pause focus is captured.
- `onPlaybackStateChanged()` logs LEVEL_HIGH when playback starts while the media pause focus is still held (surfaces players that restart audio on their own, e.g. the 01:49->02:09 pattern).
- DND auto-timer turn ON/OFF logs now include the music-active state at the moment of the transition.
- Notification update trigger log includes a music-active sample, giving a diagnostic data point while the timer is off.

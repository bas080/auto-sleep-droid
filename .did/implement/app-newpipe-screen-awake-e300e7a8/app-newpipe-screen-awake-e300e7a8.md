---
title: Investigate NewPipe report: screen stays awake after sleep timer expires
status: open
priority: 3
issue-type: task
created-at: "2026-12-04T23:22:21.217910+00:00"
---

User report: when using the app with NewPipe, the screen stays awake after the sleep duration expires and pauses the video.

## App-side behavior at timer expiry (evidence)

- Fade completes → `finishExpiry()` → `onPauseMedia()` (`MainService.kt:853`): requests `AUDIOFOCUS_GAIN_TRANSIENT` (`pauseMediaViaAudioFocus`, `MainService.kt:1417`) and **holds** it until the user is marked awake (`abandonMediaPauseFocus` only in `handleAwakeAction`, `MainService.kt:911`).
- Restores pre-fade STREAM_MUSIC volume after `PAUSE_RESET_DELAY_MS`, transitions to WAITING.
- Nothing in this path turns the screen on or keeps it on: no wake lock (the removed alarm wake lock was wake-up-alarm-only), no activity launch, no full-screen intent; the notification channel is IMPORTANCE_LOW. The app cannot be the component keeping the screen awake.

## NewPipe-side evidence

- NewPipe's video player UI sets `View.setKeepScreenOn(true)` while playing and buffering, and clears it in `onPaused()` (`VideoPlayerUi.java:865/891/899/922`).
- Known NewPipe community bug: screen never turns off after a video ends or is paused (r/NewPipe; workaround was enabling NewPipe's "Appear on top"); NewPipe issue #13358 "Screen dims during pause" is related. The pause caused by the app's audio-focus request may leave the player in a state (e.g. paused-while-buffering, or popup/PiP UI) where keep-screen-on is not cleared.
- If playback restarts while the app still holds the pause focus, the app logs "player app restarted audio on its own" and in WAITING state restarts the timer (`onPlaybackStateChanged`, `MainService.kt:354`) rather than re-pausing, so NewPipe can keep playing with the screen on.

## Questions for @bas080
- Should we ask the reporter for the EventLogger/logcat output and their config (wake-up goal enabled? NewPipe video player foreground vs background/popup? "Appear on top" setting) before deciding whether any app-side change is needed?
- Is holding `AUDIOFOCUS_GAIN_TRANSIENT` until "awake" the desired behavior, or should the app send a media-session pause (KEYCODE_MEDIA_PAUSE) and abandon focus, letting NewPipe's own pause path clear its keep-screen-on state?

### Decisions from @bas080
- Approved: switch the pause mechanism to a media-session pause with immediate focus abandon so NewPipe's own pause path clears its keep-screen-on state.
- Implemented on branch vibe/media-session-pause-6c9c75: `onPauseMedia` now dispatches `KEYCODE_MEDIA_PAUSE` down/up via `AudioManager.dispatchMediaKeyEvent`; the held `AUDIOFOCUS_GAIN_TRANSIENT` request was removed entirely (requesting and immediately abandoning focus would deliver a focus *gain* that makes players with "resume on audio focus gain" restart playback, so no focus request is made at all).
- `mediaPauseFocusRequest`/`abandonMediaPauseFocus` removed; a `mediaPausedByTimer` flag preserves the playback-restart diagnostic. Manual updated; tests rewritten around `ShadowAudioManager.dispatchedMediaKeyEvents`.
- Pending physical-device verification with NewPipe.
- Verified wake-up playback behavior: the app dispatches only KEYCODE_MEDIA_PAUSE (never a play key, MainService.kt:1471-1472), holds no audio focus, and restores STREAM_MUSIC to pre-fade volume 500 ms after pausing (restoreVolumeAfterPause, MainService.kt:311-319). So audio plays normally when the user presses play after waking, and nothing in the app (awake click, turn-off, alarm stop) starts audio automatically; covered by testAwakeActionDoesNotResumeMedia. Playing in the morning re-arms the sleep timer via the WAITING-state auto-detection (MainService.kt:365-367).

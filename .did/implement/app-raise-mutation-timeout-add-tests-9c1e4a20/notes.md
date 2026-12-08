# Raise PIT timeout and add tests for surviving mutation clusters

## Request (@bas080)
- Review of `mutation-report.zip` (latest release) showed 170 survivors concentrated in `MainService.kt` and 1,672 TIMED_OUT mutants (PIT default 3s timeout vs Robolectric test runtimes).
- Add the missing tests for the valid survivor clusters and raise the PIT timeout.

## Implementation
- `app/build.gradle`: `timeoutConstant = 60000` in the `pitest` block (default 3000ms caused 1,672 of 2,280 mutants to time out, masking real results).
- `MainServiceTest.kt`: 18 new tests targeting the survivor clusters:
  - AlarmManager layer (never asserted before): exact-alarm scheduling (`onScheduleAlarm` with `ShadowAlarmManager.setCanScheduleExactAlarms(true)`), the `setAndAllowWhileIdle` fallback path (default shadow state has exact permission denied), `onCancelAlarm` removing the scheduled alarm, snooze registering an `AlarmClock` alarm, and snooze-count reset/keep on `ACTION_WAKEUP_ALARM_EXPIRY`.
  - Min-sleep safeguard: sleep-anchored branch offset formula (kills the `min - timerDuration` -> addition mutant), no-push at required==alarm equality (via "Pushed wake alarm forward" log capture, minute-aligned alarm time), and the 14h stale sleep-start boundary (direct `applyMinSleepSafeguardOnTimerReschedule` reflection call).
  - `shouldRecordSleepStart` boundary matrix (window start inclusive, alarm time inclusive, 14h staleness inclusive).
  - Health Connect session gates: minimum-duration boundary (30 vs 29 minutes) observed through the "Health Connect:" log line, and the stale 14h session skip.
  - `calculateSleepSessionStartTime` priority and stale-window fallbacks.
  - Fade math: full fade reaches silence in exactly `TOTAL_FADE_STEPS` monotonic steps (kills float subtraction->addition and the `>=` boundary), stray fade step is a no-op, external volume change cancels and restores.
  - `onDestroy` stops the phone flip detector (registered via fade state with a shadow accelerometer).

## Verification
- No local JDK in the agent sandbox; `./gradlew :app:testDebugUnitTest` and `./gradlew pitestDebug` to be verified by CI ("Test, Build & Publish APK").

## Follow-up: label-gated mutation runs on PRs (@bas080 request)
- `.github/workflows/android-release.yml`: workflow-level `RUN_MUTATION` env = push events, or pull requests labelled `mutation`.
- PIT history restore, `pitestDebug` run, and report artifact upload now key off `RUN_MUTATION`; the release attachment stays `push`-only so PR runs can never touch the `latest` release.
- Usage: add the `mutation` label to a PR that touches core logic (MainService, alarms, safeguard/HC math); the run is incremental via the shared `pitest-history-` restore prefix. Regular PRs are unchanged and stay fast.

## Follow-up: PIT run on PR #250 with `mutation` label (run 47704933127)
- First labelled run aborted: PIT refuses to analyse with a red suite; `testProcessSleepSessionWritesHealthConnectAtMinimumDurationBoundary` failed in the coverage minion because `HealthConnectClient.getSdkStatus()` throws `ServiceNotFoundException` there.
- Fix: the three Health Connect gate tests now call `HealthConnectManager.setClientForTesting(null, false)`, short-circuiting SDK detection so the write path is synchronous and SDK-free in both Robolectric and PIT environments (commit 3145400).
- Labelled run then completed green: `pitestDebug` BUILD SUCCESSFUL in 23m 1s; TIMED_OUT 1,672 -> 1.
- Results: 2,284 mutants -> 1,181 KILLED (51.7%), 854 SURVIVED, 248 NO_COVERAGE, 1 TIMED_OUT. The old 81.4% "score" counted timeouts as detected; the honest baseline was 187 proven kills.
- Targeted clusters killed: processSleepSession 10->3 survivors, min-sleep safeguard 5->2, snoozeWakeUpAlarm 6->2, beginFadeOut/runFadeStep mostly killed, onCancelAlarm killed, calculateSleepSessionStartTime 8->6.
- Remaining valid concerns (top): wake-alarm `scheduleAlarmClockInternal` setAlarmClock path unasserted; `onDestroy` cleanup chain (observers, receivers, callbacks, PreferenceManager.shutdown) removable; HealthConnectSessionWriter coroutine path (17 survivors); pure helpers DurationUtils, PhoneFlipDetector.orientationFor, PreferenceComputations, EventLogFormatter.

## Follow-up: wake-alarm/onDestroy and pure-function tests (runs 47713178485, 47714016248)
- `MainServiceTest.kt`: wake-up-goal `setAlarmClock` scheduling (exact trigger, saved `KEY_WAKEUP_LAST_SCHEDULED_MS`, `ACTION_WAKEUP_ALARM_EXPIRY` intent), `onDestroy` unregistering the volume observer + DND receiver, clearing ringing prefs and the audio playback callback, and cancelling pending fade steps (create -> ACTIVE -> looper idle past expiry -> fade lowers volume -> destroy freezes it).
- Pure-function tests: `DurationUtils` parse boundary matrix ("0.4"/"0,4"/"0.4m" -> -1, overflow variants -> Int.MAX_VALUE), `PhoneFlipDetector` tie-breaker orientation classes and settle-hold `>=` boundary, `EventLogFormatter` marker stripping + bold span on HIGH, `PreferenceComputations` elastic-step half-day boundary, session-phase boundaries, and `calculateCurrentWakeTime` +/-12h anchoring matrix, new `FeedbackEmailHelperTest` (payload sections, storage MB via `ShadowStatFs`, clipboard copy).
- Two test iterations: `calculateCurrentWakeTime` anchors to *now's* date (a wake time 12h behind now resolves to the previous day's wake time), and the create-time already-expired timer path never starts the fade because `beginFadeOut` is guarded by `isEnabled = state != State.OFF` - the test was rewritten through the live expiry path; the underlying behaviour is filed as issue #251.
- Final run 47714016248 green in 18m46s. Totals: KILLED 1,181 -> 1,229, SURVIVED 854 -> 810, NO_COVERAGE 248 -> 244, honest score 51.7% -> 60.2%.
- Cluster deltas (survivors): scheduleAlarmClockInternal 3->2, onDestroy 10->3, cancelTimerCallbacks 6->4, DurationUtils 16->13, PhoneFlipDetector 12->7, EventLogger 24->21, PreferenceComputations 11->5, FeedbackEmailHelper 8->5.
- Remaining survivors in these clusters are dominated by Kotlin `Intrinsics.checkNotNull` removals (unkillable framework noise), documented equivalents (PhoneFlipDetector sign negations, EventLogger timestamp boundary, FeedbackEmailHelper memory division in Robolectric), log-call removals, and defense-in-depth callback cancels masked by state guards.
- Larger untouched fish: HealthConnectSessionWriter coroutine path (~17 survivors) and the UI logic layer (~350 survivors).

## Follow-up: fix #251 and remove the dead create-time fade call (@bas080 request)
- `MainService.initializeEnabledTimerState` called `beginFadeOut(initialVolume)` while the state machine was still `OFF`; since `isEnabled = state != State.OFF`, the guard in `beginFadeOut` always rejected it - a call that could never do anything (dead effect), and the reason a create-time expired timer never faded (issue #251).
- Fix: the expired branch now calls `startTimer(configuredDurationMinutes, savedEndsAt, false)` first - entering the state machine properly (`transitionTo(ACTIVE)` -> `handleActiveStateTransition`) - and then `beginFadeOut(initialVolume)`, which now passes the guard because the state is `ACTIVE`. The fade therefore starts synchronously, preserving the existing contract that `initializeTimerState` returns with state `FADING` (relied on by `testFadingTimerResetWorksWithBothVolumeUpAndVolumeDown`); the pending zero-delay expiry runnable posted by `scheduleExpiry` is cancelled by the `ACTIVE` -> `FADING` transition.
- Wake-alarm side effects are safe with a past `timerEndsAt`: `calculateScheduledAlarm` anchors to now's date (next day if <= now), so no past wake alarm can be scheduled; `onScheduleAlarm` with a past trigger simply fires immediately on device.
- Regression test `testServiceCreationWithExpiredTimerStartsFadeOut`: create with `timer_ends_at = now - 1s`, volume 10 -> state is `FADING` immediately, volume drops, and after the fade completes the service returns to `WAITING` with the pre-fade volume restored (the designed end state: media paused, volume reset). First attempt wrongly asserted volume == 0; `onPauseMedia` schedules `restoreVolumeAfterPause` 500ms after the fade finishes, which restores `volumeBeforeFade`.

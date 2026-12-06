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

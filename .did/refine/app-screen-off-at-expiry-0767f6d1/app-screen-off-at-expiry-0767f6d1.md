---
title: Optionally turn the screen off at sleep timer expiry
status: open
priority: 3
issue-type: task
created-at: "2026-12-05T10:08:48.197629+00:00"
---

Question from the NewPipe keep-screen-on investigation: can the app turn the screen off for the user even if a player (NewPipe) keeps the screen on? Is it possible?

## What is not possible

- Overriding another app's `FLAG_KEEP_SCREEN_ON` or screen wake lock: wake locks are reference-counted and the flag is per-window; only the owning app can clear it. No public API exists to cancel another app's hold.
- Lowering `Settings.System.SCREEN_OFF_TIMEOUT` does not help: `FLAG_KEEP_SCREEN_ON` bypasses the timeout entirely.
- `PowerManager.goToSleep()` requires the signature-level `DEVICE_POWER` permission (system apps only).

## What is possible (OS-approved lock-screen actions)

1. **AccessibilityService `performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)`** (API 28+): same effect as the power button; keeps biometric unlock and SmartLock working. Requires the user to enable an accessibility service (sensitive grant; fine on F-Droid, scrutinized on Play). Standard approach for lock-screen apps (e.g. Nova Launcher).
2. **Device Admin `DevicePolicyManager.lockNow()`**: works on all API levels (minSdk 26 fallback), but disables biometric unlock after locking (PIN/pattern required) and does nothing when lockscreen security is None/Slide. Device admin is being phased out for consumer apps.
3. Root/Shizuku `input keyevent 26`: not realistic for typical users.

## Implementation shape if pursued

- Opt-in setting "Turn screen off when the sleep timer expires" (default off), plus accessibility service component + config XML, deep-link onboarding to accessibility settings, manual.html and README documentation.
- Invoke after media pause confirms (`mediaPausedByTimer`) and only if `PowerManager.isInteractive`; API 26/27 fallback decision needed.

### Questions for @bas080
- Is this feature wanted at all, given PR #246 makes NewPipe clear its own keep-screen-on when paused via media key (stuck flag remains possible for paused-while-buffering/popup states)?
- If yes: accessibility-only (API 28+ required) or accessibility + device-admin fallback for API 26/27?
- Should the screen-off fire immediately after pause, or after a grace delay (e.g. 60 s) to avoid locking mid-interaction?

# Simplify notification: click opens settings only, text-only content

## Request (@bas080)
- Remove the "click notification to mark awake" feature. Tapping the notification must only open the settings (main UI).
- Notification text: no emoji, short, text only. Show status only when something is on / an action is upcoming (no "sleep timer is off" line).
- User approved copy: ringing "Alarm ringing — volume or flip to snooze", snoozed "Snoozed until HH:MM", countdown "Fades out at HH:MM", fading "Fading volume — pausing media", waiting "Waiting for playback", scheduled alarm line "Alarm at HH:MM" (user rejected "Wake at ..." as inaccurate).

## Implementation
- MainService: notificationClickIntent() now always returns a MainActivity activity PendingIntent; removed ACTION_NOTIFICATION_CLICK, handleNotificationClickAction(), and shouldShowAwakeAction() (no longer used by production code).
- Title is always the app name (removed notification_click_when_awake).
- Removed the ⏰/⏸ (U+23F0/U+23F8) emoji prefixes; countdown now uses existing active_text "Fades out at %1$s".
- Added KEY_WAKEUP_ALARM_SNOOZED_UNTIL_MS persisted at snooze time so "Snoozed until HH:MM" shows the real re-ring time; cleared whenever the alarm leaves the snoozed state.
- "Alarm at HH:MM" line suppressed while ringing/snoozed (redundant with status).
- Removed now-unused timer_off string (en + es).
- Tests: awake-window click intent now asserted to open MainActivity; click-triggers-awake and repeated-click tests removed; new testNotificationShowsTextOnlyContentWhenRinging.
- Docs: manual.html (Notification Controls + Stop Alarm sections) and README alarm flow updated.

## Verification
- Local build not possible in sandbox (no JDK/Android SDK); validated via GitHub Actions on PR.


## Follow-up request (@bas080): resume media on auto-awake
- After three snoozes the user is considered awake (existing handleAwakeAction path, incl. Health Connect record when enabled).
- On that automatic path only, dispatch a media session PLAY key down/up so media paused by the timer resumes.
- Implemented resumeMediaViaMediaSession() (KEYCODE_MEDIA_PLAY down + up with same 50 ms key-up delay); manual "I'm Awake" still never resumes media.
- Test added: testSnoozeThresholdAutoAwakeResumesMediaWithPlayKey.

## Follow-up (@bas080): no "I'm Awake" tap remains
- Confirmed: after removing the notification click path, nothing in the app sends ACTION_AWAKE; label_awake/action_awake/desc_awake strings are unused.
- Awake is reached only automatically: after 3 snoozes (volume/flip, now with media play resume) or via existing awake-window detection.
- Manual corrected to remove the incorrect "tap I'm Awake in the main UI" instruction.

## Decision (@bas080): keep awake registration automatic only
- No manual "I'm Awake" control will be re-added. Awake is registered only via the 3-snooze threshold (with media play resume) or an external ACTION_AWAKE intent.
- Note: PreferenceComputations.SHOULD_SHOW_AWAKE_ACTION is now unused by production code (it only drove the removed notification click hint); kept for now, covered by its own tests.
## Open questions
- None blocking. Physical device verification (ringing/snoozed text, tap-to-open behavior) pending user confirmation before moving to .did/complete/.

# Add mutation testing to CI

## Request (@bas080)
- Include mutation testing as part of CI, minimal to start, so test quality and dead-code discovery can improve over time.

## Implementation
- Tool: PIT via the Android-maintained Gradle plugin `pl.droidsonroids.pitest` 0.3.0 (upstream `info.solidsoft.pitest` does not support Android modules; this fork supports AGP 8.5.1+, creates `pitestDebug` for the debug variant).
- app/build.gradle: applied the plugin and added a minimal `pitest` block: targetClasses/targetTests limited to the app package, HTML+XML reports, no timestamped report dirs, 4 threads, `excludeMockableAndroidJar = true` (required for Robolectric per the plugin README), `failWhenNoMutations = false` (untested/dead code should show in the report, not break the build).
- CI: new separate `mutation-tests` job in android-release.yml running `./gradlew pitestDebug` in parallel with the main build job; the run step has `continue-on-error: true` for now so flaky Robolectric-under-PIT behavior cannot block PRs, and the report is uploaded as the `mutation-report` artifact on every run.
- Deliberately not done yet (improvement path): mutation/test-strength score thresholds, arcmutate Kotlin plugin for Kotlin-aware mutators, trimming mutator set, wiring scores into PR checks.

## Verification
- GitHub Actions on this PR: mutation-tests job runs and uploads the report; main build job stays green.

## Open questions
- None blocking. Once the first reports are stable, consider a mutationThreshold and removing continue-on-error.

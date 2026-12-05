# Add mutation testing to CI

## Request (@bas080)
- Include mutation testing as part of CI, minimal to start, so test quality and dead-code discovery can improve over time.

## Implementation
- Tool: PIT via the Android-maintained Gradle plugin `pl.droidsonroids.pitest` 0.3.0 (upstream `info.solidsoft.pitest` does not support Android modules; this fork supports AGP 8.5.1+, creates `pitestDebug` for the debug variant).
- app/build.gradle: applied the plugin and added a minimal `pitest` block: targetClasses/targetTests limited to the app package, HTML+XML reports, no timestamped report dirs, 4 threads, `failWhenNoMutations = false` (untested/dead code should show in the report, not break the build). The mockable android jar stays on the PIT classpath (default `excludeMockableAndroidJar = false`); mutations are restricted to the app package so stub classes are never mutated.
- CI: mutation steps run inside the single `build-test-release` job (user request: mutation tests must run in the same job as test build and publish), after the versioned-release step: `./gradlew pitestDebug` with `continue-on-error: true` for now so PIT issues cannot block releases, and the report uploaded as the `mutation-report` artifact.

## First run diagnosis
- Separate-job run (GitHub Actions run 47565555374): `pitestDebug` exited 1 after ~1m30s. PIT coverage minion died with `PitError: Coverage generation minion exited abnormally! (UNKNOWN_ERROR)`; the minion itself logged `Could not find class definition for android/content/ComponentName` while PIT instrumented `BootReceiverTest`. Cause: `excludeMockableAndroidJar = true` removed the mockable android jar from the minion classpath, so android framework classes could not be resolved during coverage instrumentation (Robolectric's android-all jar is only fetched at test runtime, not on the classpath). Fix: drop the exclude flag; `targetClasses` already confines mutation to the app package.
- Second failure (run 47566508064): PIT refused to start analysis because 140 of 222 tests failed without mutation, all in Robolectric tests touching app resources or the application class (`Resources$NotFoundException` for app resource IDs, one `android.app.Application cannot be cast to AutoSleepApplication`). Robolectric tests that never touch app resources passed. Root cause: AGP 8.13.2 generates Robolectric's `com/android/tools/test_config.properties` under `build/intermediates/unit_test_config_directory/debugUnitTest/generateDebugUnitTestConfig/out`, but the plugin still points PIT at the old `intermediates/unitTestConfig/test/debug` path, so Robolectric found no config and fell back to a default manifest without app resources. Fix: `pitestTestCompile files("${buildDir}/intermediates/unit_test_config_directory/debugUnitTest/generateDebugUnitTestConfig/out")` puts the real config directory on the PIT classpath. With this, the full suite is green under PIT — no Arcmutate licence needed for Robolectric support.

## Result
- Run 47568339702 (same job as test/build/publish, mutation steps last): coverage in 20s, analysis 2773s, `pitestDebug` exit 0, `BUILD SUCCESSFUL in 46m 17s`. 2280 mutations generated, 1864 killed = 82% score. Runtime is dominated by Robolectric tests re-running per mutant; acceptable for now since the steps run after the APK and release steps. Future runtime levers: PIT history/incremental analysis (PIT 1.22.1 bundled by plugin 0.3.0 supports withHistory), narrower targetClasses or mutator set, or Arcmutate diff-based analysis.
- Deliberately not done yet (improvement path): mutation/test-strength score thresholds, arcmutate Kotlin plugin for Kotlin-aware mutators, trimming mutator set, wiring scores into PR checks.

## Cadence and artifacts (user decisions)
- Mutation analysis runs on `push` events only (merges to master and versioned tag pushes); skipped for pull requests and other events so PRs stay fast. No scheduled runs (user rejected the every-2-months schedule in favour of running on master changes).
- PIT history enabled (`withHistory`, `historyInputLocation`/`historyOutputLocation` at `app/build/pitest-history.bin`; PIT 1.22.1 bundled by plugin 0.3.0 still has built-in history). The file is cached across runs with `actions/cache@v6` keyed `pitest-history-<sha>` with a `pitest-history-` restore prefix, so master pushes run incrementally; if the cache is evicted (7 days without access) the next run silently degrades to full analysis.
- The HTML/XML report zip (`mutation-report.zip`) is uploaded to the release each push creates: the `latest` release on master pushes, the versioned release on tag pushes. The artifact upload remains as a fallback.
- `continue-on-error: true` kept until reports are trusted; remove once stable.

## Verification
- GitHub Actions on this PR: mutation-tests job runs and uploads the report; main build job stays green.

## Open questions
- None blocking. Once the first reports are stable, consider a mutationThreshold and removing continue-on-error.

## Completion
- PR #249 merged to master (d9ae7ca).
- First master-push run (47578799468) verified the full pipeline: coverage 28s, analysis 2911s, 2284 mutations, 1859 killed = 81%, `pitestDebug` exit 0, `BUILD SUCCESSFUL in 48m 37s`.
- `mutation-report.zip` attached to the `latest` release; PIT history cache saved (`pitest-history-d9ae7ca...`, 130 KB) so subsequent master pushes run incrementally.

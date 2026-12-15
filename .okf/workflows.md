---
type: Playbook
title: Workflows
description: Build, deploy, and verification commands for kCalc.
tags: [build, test, deps]
---

# Workflows

## Setup
Prerequisites (JDK 21, Android SDK packages, `ANDROID_HOME`, phone USB debugging) are in
[BUILDING.md](../BUILDING.md#prerequisites). Run commands from the repo root with the Gradle wrapper.

Agents in the bwrap sandbox need `~/Android/Sdk` (ro), `~/.gradle` (rw) and `~/.android` (rw) in `paths.conf`. If
one is missing, ask the user to add it rather than working around it. The sandbox can't open USB devices (`nodev`), so
an adb server started inside it sees no phone: kill it and ask the user to run `! adb devices`, which starts the
server on the host; sandboxed `adb` then connects to it on port 5037.

## Build and deploy
- `./gradlew assembleDebug`: build; APK at `app/build/outputs/apk/debug/app-debug.apk`.
- `./gradlew installDebug`: build and install on the connected phone.
- `adb shell am start -n com.djnitehawk.kcalc/.MainActivity`: launch after install.
- Release: pushing a `v*` tag runs `.github/workflows/release.yml`, which signs with the `KEYSTORE_BASE64` /
  `KEYSTORE_PASSWORD` secrets and publishes a GitHub release; details in [BUILDING.md](../BUILDING.md#release). Gradle
  properties drive it: `kcalcVersionName` (from the tag) and `kcalcVersionCode` (workflow run number; renaming the
  workflow file resets it, breaking updates), and `kcalcKeystore` / `kcalcKeystorePassword` / `kcalcKeyAlias` for
  signing (locally only in `~/.gradle/gradle.properties`, never the repo; without them `assembleRelease` silently emits
  `app-release-unsigned.apk`). Never generate, replace, or rotate the release key: updates signed with another key
  won't install over existing ones.

## Verification
`./gradlew testDebugUnitTest` is the minimum check after a change (it also compiles Kotlin); there are no lint or
formatter configs. Coverage report and CI: [BUILDING.md](../BUILDING.md#test).

Tests live in `app/src/test/kotlin/com/djnitehawk/kcalc/` and run on Robolectric (JVM, no device).
- `AppTest.resetAppState` clears each prefs file and the process-wide state (`BudgetStore.reset()`,
  `CalcStore.failedAt`, `KastListener.connected`) before every test; add any new prefs file or static state there.
- Tests must never call Visa: build `CalcStore` with `testCalc`'s fake fetcher. `MainActivityTest` gets the real
  fetcher, so it caches a fresh rate first.
- Backup tests use MockWebServer, injected Drive access and WorkManagerTestInitHelper. For Google OAuth client
  registration and live checks with a separate test account, see [BUILDING.md](../BUILDING.md#google-drive-backup).
- Home expenses that must survive a reload (`reloaded()`, `switchMode`, prefs written directly) need recent times
  (`recent + n`), since loading drops months before the last 3.
- Reading plain (non-semantics) state right after a UI action may need `compose.waitForIdle()`: effects run a frame
  later.
- Delays in composition run on the test's `mainClock`: advance it past them (e.g. `PICK_PAUSE`) rather than waiting.
- Robolectric's default (legacy) graphics measures text far narrower than a device, so tests that depend on text
  width (wrapping, ellipsis) need `@GraphicsMode(GraphicsMode.Mode.NATIVE)` on the test.

Changes visible only on the device (layout, real notifications) still need a manual check on the phone. To run the
full listener flow (parse, prompt, Add / Ignore) without a real purchase on any build, post
`adb shell "cmd notification post -t KAST <unique-tag> '\$8.12 spent at Test Cafe'"`: `isKast` accepts shell
notifications titled `KAST` (listener access must be granted; Add records a real expense). The Add path alone can be
faked on a debug build: with kCalc's process dead (`run-as com.djnitehawk.kcalc kill -9 <pid>`, not force-stop, which
unbinds the listener), add `<boolean name="<id>" value="true" />` to `shared_prefs/kast_prompts.xml` via `run-as`, then
`am start -n com.djnitehawk.kcalc/.MainActivity -a com.djnitehawk.kcalc.ADD_EXPENSE --ei id <id> --el cents <n>
--es description <text>` (optional `--el time <ms>`).

Phone data is the user's real data. Around any live test over adb: back up the app's preferences first
(`shared_prefs/`, reachable via `run-as`). WorkManager's schedule lives separately: keep automatic Drive uploads
off while using sample data and restore the original schedule afterward. Clear preferences so the test starts
from a clean slate, and restore the backup when testing ends. Kill kCalc's process before clearing or restoring,
or its in-memory prefs can be written back over the
files. Android restarts the process within a second to rebind `KastListener`, which can load the old prefs before the
swap, so kill, write, then kill again before launching. To swap in sample data, replace only `budget.xml`: a zeroed
`kast_listener` `lastPostTime` makes the listener prompt again for KAST notifications still in the shade.

## README screenshots
`docs/screenshots/` holds six shots, shown 3×2 in the README: home weeks and categories, the home Edit Budget
dialog with categories, travel expense log, Card, ATM. Home mode holds the user's real budget, so shoot it only with sample data loaded after the
backup above, then restore (owner choice). Capture with `adb exec-out screencap -p`, crop the top 130 px (status bar)
and scale to 540 px wide.

## Dependencies
Versions live in `build.gradle.kts` (AGP, Kotlin Compose plugin), `app/build.gradle.kts` (SDK levels, Compose BOM,
`activity-compose`, WorkManager, Google Play services auth), and `gradle/wrapper/gradle-wrapper.properties`. Repositories are declared only in
`settings.gradle.kts` (`FAIL_ON_PROJECT_REPOS`). Newer Compose libraries may require raising `compileSdk` and
installing that platform with `sdkmanager`.

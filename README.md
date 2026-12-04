# KASTmate

A personal Android app built with Kotlin and Jetpack Compose. It has three tabs:

- **Budget**: a balance and an expense log. Expenses can be edited, and a deleted expense can be restored with Undo.
  Tap the balance for this month's weekly breakdown; long press it to edit the balance.
- **ATM** and **Card**: estimate what a KAST card withdrawal or purchase abroad costs in USD. Both tabs share the
  currency, amount, exchange rate and fee settings (⋮ > Fee settings). Exchange rates come from Visa's public exchange
  rate calculator. If Visa can't be reached, the last fetched rate is used, or you can enter one by hand.

KASTmate can also watch the KAST app's transaction notifications and offer to add each purchase to the budget. Turn it on
from Budget ⋮ > KAST notifications: allow KASTmate to post notifications, then grant it notification access.

The app is built from the command line with Gradle, no Android Studio.

## Install

1. Download the latest `KASTmate-<version>.apk` from the Releases page on your phone and open it. Allow your browser to
   install unknown apps when Android asks.
2. To use KAST notifications on Android 13 or later, Android first blocks notification access for apps installed this
   way. Open Settings > Apps > KASTmate, tap ⋮ > Allow restricted settings, then turn on KAST notifications in KASTmate.

To get updates automatically, add this repository's URL to [Obtainium](https://github.com/ImranR98/Obtainium).

## Prerequisites

- JDK 21 (`jdk21-openjdk`), Gradle (`gradle`) and adb (`android-tools`) from the Arch repos.
- Android SDK in `~/Android/Sdk` with:
  - `cmdline-tools/latest`
  - `platform-tools`
  - `platforms;android-37.2` (needed by the current Compose libraries)
  - `build-tools;36.0.0`
- Environment (fish):
  ```fish
  set -Ux ANDROID_HOME ~/Android/Sdk
  fish_add_path ~/Android/Sdk/cmdline-tools/latest/bin ~/Android/Sdk/platform-tools
  ```
- Phone: Developer options enabled (tap Build number 7 times) and USB debugging on. `adb devices` should list the phone as `device`.

## Build

```fish
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

## Deploy to the phone

Build and install in one step:

```fish
./gradlew installDebug
```

Or install an already built APK and launch it:

```fish
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.djnitehawk.kcalc/.MainActivity
```

## Release

Pushing a `v*` tag runs `.github/workflows/release.yml`, which builds a signed APK and publishes it as a GitHub release
named after the tag. The tag sets `versionName` (`v1.2` gives `1.2`) and the workflow run number sets `versionCode`, so
there is nothing to bump. Renaming the workflow file restarts its run numbers at 1, and Android won't install a lower
`versionCode` over a higher one, so keep the file name.

Every release must be signed with the same key: Android refuses to install an update signed with a different one, so
losing the key means users must uninstall, which deletes their data. Back up the keystore and its password somewhere
outside this repository; GitHub secrets can't be read back.

One-time setup: create the keystore (keytool asks for a password), then store it and its password as repository secrets.

```fish
mkdir -p ~/keys
keytool -genkeypair -keystore ~/keys/kcalc-release.p12 -storetype PKCS12 -alias kcalc -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=kCalc"
base64 -w0 ~/keys/kcalc-release.p12 | gh secret set KEYSTORE_BASE64
gh secret set KEYSTORE_PASSWORD
```

To release:

```fish
git tag v1.2
git push origin v1.2
```

To build a signed release locally (for testing), add to `~/.gradle/gradle.properties` (never to this repository) and
run `./gradlew assembleRelease`. Without these, the output is `app-release-unsigned.apk`. Local builds get
`versionName` `dev` and `versionCode` 1, so they won't install over a published release.

```properties
kcalcKeystore=/home/<you>/keys/kcalc-release.p12
kcalcKeystorePassword=<password>
kcalcKeyAlias=kcalc
```

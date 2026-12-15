# Building KASTmate

The app is built from the command line with Gradle, no Android Studio.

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

## Google Drive backup

The app builds without Google credentials. To enable Drive access for an APK, register its signing certificate
in the Google Cloud project used for KASTmate. Keep the same project for future releases so they can find the
same [private app data](https://developers.google.com/workspace/drive/api/guides/appdata).

1. For a single Google account, use [Personal mode](https://console.cloud.google.com/auth/overview/personal).
   Only the creator can authorize Drive access. Select Android and enter the details below. For an External
   project, configure branding and audience instead. [Testing grants expire after seven days](https://support.google.com/cloud/answer/15549945).
2. Run `./gradlew :app:signingReport`. During setup or under [Clients](https://console.cloud.google.com/auth/clients) create an
   Android OAuth client for package `com.djnitehawk.kcalc` and the SHA-1 of the APK's signing certificate. Register
   debug and release separately. If the release key is only available in CI, use
   `apksigner verify --print-certs KASTmate-<version>.apk` on an existing signed release to get its SHA-1.
   [Android authorization](https://developer.android.com/identity/authorization) uses the package and certificate.
   No OAuth secret or client ID belongs in the APK.
3. Enable the [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) in that
   project. The only Drive scope KASTmate uses is `https://www.googleapis.com/auth/drive.appdata`.

For a live check, use a dedicated test project and account with sample expenses in both modes. Connect, enable automatic
backup, change an expense and use Back Up Now. On a clean installation connect the same account, verify that it
offers the existing backup, restore and check both ledgers and calculator settings. Avoid replacing a real backup.

## Test

```fish
./gradlew testDebugUnitTest
```

The tests run on the JVM with Robolectric, so no phone or emulator is needed (the first run downloads Robolectric's
Android runtime). The report is at `app/build/reports/tests/testDebugUnitTest/index.html`. For line and branch coverage,
run `./gradlew createDebugUnitTestCoverageReport` and open `app/build/reports/coverage/test/debug/index.html`.

GitHub Actions runs the tests on every pull request (`.github/workflows/test.yml`), and the release workflow runs them
before building, so a failing test stops the release.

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
mkdir -p ~/.keys
keytool -genkeypair -keystore ~/.keys/kcalc-release.p12 -storetype PKCS12 -alias kcalc -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=kCalc"
base64 -w0 ~/.keys/kcalc-release.p12 | gh secret set KEYSTORE_BASE64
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
kcalcKeystore=/home/<you>/.keys/kcalc-release.p12
kcalcKeystorePassword=<password>
kcalcKeyAlias=kcalc
```

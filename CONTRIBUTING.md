# Contributing to Modemade Music

## Build and install

Clone with submodules (`git clone --recurse-submodules https://github.com/gregmking/modemade-music.git`) or initialize an existing checkout with `git submodule update --init --recursive`. The UI commit is pinned by the Git tree; do not fetch a mutable branch as part of the build.

Use Android Studio with Android SDK 37.2 installed (the Gradle Android plugin may download the required SDK), JDK 21 and the checked-in Gradle wrapper. The app runs on Android 13+ and targets Java 17 bytecode. See `gradle/libs.versions.toml` and `app/build.gradle.kts` for the authoritative versions.

```sh
./gradlew :app:installMaterialDebug
./gradlew :app:installNothingDebug
./gradlew :app:installOneuiDebug
```

On Windows, use `gradlew.bat` (PowerShell: `.\gradlew.bat`). In Android Studio select `materialDebug`, `nothingDebug` or `oneuiDebug` from Build Variants before running.

| Variant | Application ID | Signing |
| --- | --- | --- |
| materialDebug | com.gregmking.modemade.music.material.debug | Android debug key |
| nothingDebug | com.gregmking.modemade.music.nothing.debug | Android debug key |
| oneuiDebug | com.gregmking.modemade.music.oneui.debug | Android debug key |
| materialRelease | com.gregmking.modemade.music | signed for each release |
| nothingRelease | com.gregmking.modemade.music | signed for each release |
| oneuiRelease | com.gregmking.modemade.music | signed for each release |

The debug flavors install side by side and have separate storage; neither replaces Refrain. The release flavors use the same application ID, signing key and version code, and compatible database schemas, so one can be installed over another. Gradle builds them unsigned; the maintainer signs them for a release. Never commit a signing key or password.

All flavors use the pinned shared UI library. The same common app state is rendered by its compile-time selected skin.

## Trying it on a phone over Wi-Fi

Turn on Wireless debugging in the phone's developer options, choose Pair device with pairing code, and use the addresses it shows. The pairing address and the connection address have different ports. A computer needs pairing once.

```sh
adb pair <address>:<pairing port>
adb connect <address>:<port>
./gradlew :app:installNothingDebug
./gradlew :app:connectedNothingDebugAndroidTest
```

The last command runs the device tests on every phone that is connected. Every look installs on any phone, beside the others.

## Test

```sh
./gradlew :app:lintMaterialDebug :app:lintNothingDebug :app:lintOneuiDebug :app:testMaterialDebugUnitTest :app:testNothingDebugUnitTest :app:testOneuiDebugUnitTest :app:assembleMaterialDebug :app:assembleNothingDebug :app:assembleOneuiDebug :app:assembleMaterialDebugAndroidTest :app:assembleNothingDebugAndroidTest :app:assembleOneuiDebugAndroidTest --console=plain
./gradlew :app:checkSkinIsolation --no-configuration-cache --console=plain
```

CI uses the same checks, validates the wrapper, verifies runtime graph isolation and tracked Room schemas, and keeps failure reports, test results, host renders when produced and successful debug APK artifacts. Debug variants support pseudolocales; test English (XA), Arabic (XB), light/dark, large fonts and narrow/expanded widths. Keep all UI text in string resources.

Release builds are made only for a release, by the Release check workflow: start it from the Actions tab on `main`, or push a version tag. It signs and publishes nothing. It also checks the application IDs, versions, permissions and exact skin-specific licenses of every packaged APK, with `modemade-ui/scripts/check_release.py`. When a permission is meant to change, change `tools/permissions.txt` (or `tools/permissions-material.txt`) with it.

Do not treat a successful build or unit test as physical-device playback validation.

## Changes

Read [ARCHITECTURE.md](ARCHITECTURE.md) and [docs/feature-parity.md](docs/feature-parity.md) before porting code. Work on branches with reviewed pull requests to main. Record source version/commit and preserve license/third-party notices for reused code. Avoid copying old IDs, credentials, signing config, store metadata, artwork or generated files. New release publication requires its own review.

### Optional actual Android emulator smoke

The separate Music device-smoke workflow uses the source-proven Gradle-managed Pixel 6 API 34 AOSP ATD emulator and debug APKs (no release signing). The instrumentation test generates an isolated silent WAV through MediaStore, grants the test app its audio permission, uses the real setup and Songs UI, and verifies Media3 position advance, pause and seek. Run when an emulator with hardware acceleration is available:

```sh
./gradlew :app:modemadeSmokeApi34MaterialDebugAndroidTest :app:modemadeSmokeApi34NothingDebugAndroidTest :app:modemadeSmokeApi34OneuiDebugAndroidTest -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect --console=plain
```

This tests actual Android/MediaStore/session interaction, not audible output or physical-device/OEM behavior. Verify on physical targets before signed publication: new-install grant/deny/revoke; removable storage loss/replug; screen-off background/resume/headset/Bluetooth/notification; Android Auto on real host; external Open with/voice; widget resize/action/restart; TalkBack and large text/RTL, insets/IME; Nothing and Pixel dynamic wallpaper/haptics; backup/import/share behavior; and same-signer release upgrade/skin replacement on a disposable install. Do not claim physical verification from emulator or host tests.

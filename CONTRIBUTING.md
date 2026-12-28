# Contributing to Modemade Music

## Build and install

Use Android Studio with Android SDK 37.2 installed (the Gradle Android plugin may download the required SDK), JDK 21 and the checked-in Gradle wrapper. The app runs on Android 13+ and targets Java 17 bytecode. See `gradle/libs.versions.toml` and `app/build.gradle.kts` for the authoritative versions.

```sh
./gradlew :app:installMaterialDebug
./gradlew :app:installNothingDebug
```

On Windows, use `gradlew.bat` (PowerShell: `.\gradlew.bat`). In Android Studio select `materialDebug` or `nothingDebug` from Build Variants before running.

| Variant | Application ID | Signing |
| --- | --- | --- |
| materialDebug | com.gregmking.modemade.music.material.debug | Android debug key |
| nothingDebug | com.gregmking.modemade.music.nothing.debug | Android debug key |
| materialRelease | com.gregmking.modemade.music | unsigned in the foundation |
| nothingRelease | com.gregmking.modemade.music | unsigned in the foundation |

The two debug flavors install side by side and have separate storage; neither replaces Refrain. Both future signed release flavors use the same application ID and will need the same signing key, compatible version codes and compatible database schema to switch styles in place. Release keystores and credentials are deliberately not configured yet. Do not generate, copy or commit any production keys in foundation work.

The two flavors currently render the same neutral placeholder, with a variant label for testing. Reusable components and the actual design implementations will come from Modemade UI after its API is ready.

## Test

```sh
./gradlew :app:lintMaterialRelease :app:lintNothingRelease :app:testMaterialDebugUnitTest :app:testNothingDebugUnitTest :app:assembleMaterialDebug :app:assembleNothingDebug :app:assembleMaterialRelease :app:assembleNothingRelease :app:bundleMaterialRelease :app:bundleNothingRelease --console=plain
```

CI uses the same checks, validates the wrapper and all four packaged APK variant application IDs using `python3 tools/verify-apk-identities.py`, and keeps failure reports. Debug variants support pseudolocales; test English (XA), Arabic (XB), light/dark, large fonts and narrow/expanded widths. Keep all UI text in string resources. Do not treat a successful unsigned build or unit test as physical-device playback validation.

## Changes

Read [ARCHITECTURE.md](ARCHITECTURE.md) and [docs/feature-parity.md](docs/feature-parity.md) before porting code. Work on branches with reviewed pull requests to main. Record source version/commit and preserve license/third-party notices for reused code. Avoid copying old IDs, credentials, signing config, store metadata, artwork or generated files. New release publication requires its own review.

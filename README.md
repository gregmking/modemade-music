# Modemade Music

An experimental open-source Android local music player, built to use different design languages without changing how music is indexed or played.

**Status: foundation only.** The current app launches a neutral placeholder in two build flavors. It does not yet read or play audio, implement either design language, or replace [Refrain](https://github.com/gregmking/Refrain). No production releases are available.

## Direction

- Local-first music, without accounts, advertising, telemetry, or a streaming service.
- Shared [Modemade UI](https://github.com/gregmking/modemade-ui) components with Material 3 Expressive and independently developed Nothing OS-inspired implementations. Neither variant is an official OEM product.
- One app-owned library, database, playback session and settings implementation across both visual styles.
- A fresh app identity and data directory separate from Refrain. Existing Refrain features are the reference, not functionality already available here.

## Build

Android 13 or newer (API 33+) is required. Use JDK 21 to run Gradle (the app targets JVM 17) and the checked-in wrapper.

```sh
./gradlew :app:assembleMaterialDebug :app:assembleNothingDebug
```

For installation, testing, and the application-ID contract, see [CONTRIBUTING.md](CONTRIBUTING.md). Read [ARCHITECTURE.md](ARCHITECTURE.md), the [feature parity plan](docs/feature-parity.md), [privacy scope](PRIVACY.md), and [security policy](SECURITY.md) for project details.

## License and attribution

MIT: see [LICENSE](LICENSE). Gradle wrapper distribution files are licensed by their upstream project; see [third-party notices](NOTICE.md). No original Refrain backend or design code has been ported in this foundation change.

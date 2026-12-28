# Modemade Music

An experimental open-source Android local music player, built to use different design languages without changing how music is indexed or played.

**Status: Experimental local-playback vertical slice.** The local library, permission/folder setup, real Media3 playback session, and Music/Now Playing screens are implemented in both visual flavors. This remains an experimental subset of [Refrain](https://github.com/gregmking/Refrain), not full feature parity, and no production releases are available. Physical-device playback and accessibility checks remain outstanding.

## Direction

- Local-first music, without accounts, advertising, telemetry, or a streaming service.
- Shared [Modemade UI](https://github.com/gregmking/modemade-ui) components with Material 3 Expressive and independently developed Nothing OS-inspired implementations. Neither variant is an official OEM product.
- One app-owned library, database, playback session and settings implementation across both visual styles.
- A fresh app identity and data directory separate from Refrain. Existing Refrain features are the reference, not functionality already available here.

## Build

Android 13 or newer (API 33+) is required. Use JDK 21 to run Gradle (the app targets JVM 17) and the checked-in wrapper.

```sh
git submodule update --init --recursive
./gradlew :app:assembleMaterialDebug :app:assembleNothingDebug
```

For installation, testing, and the application-ID contract, see [CONTRIBUTING.md](CONTRIBUTING.md). Read [ARCHITECTURE.md](ARCHITECTURE.md), the [feature parity plan](docs/feature-parity.md), [privacy scope](PRIVACY.md), and [security policy](SECURITY.md) for project details.

## License and attribution

MIT: see [LICENSE](LICENSE). Gradle wrapper distribution files are licensed by their upstream project; see [third-party notices](NOTICE.md). Reused MIT source and licensed shared UI assets are recorded in [NOTICE.md](NOTICE.md) and the [backend port notes](docs/backend-port.md).

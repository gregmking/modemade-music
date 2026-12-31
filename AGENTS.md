# AGENTS.md

## Scope

Modemade Music is a fresh, local-first Android music-player project, not a rebrand in place of Refrain. It integrates the pinned shared UI, shared local library, one Media3 media-library service and skin-specific real renderer; see [README](README.md), [architecture](ARCHITECTURE.md), [feature parity](docs/feature-parity.md), [library and data](docs/library-and-data.md), and [privacy scope](PRIVACY.md). Do not claim a feature is supported until implemented and verified.

- Kotlin/Compose, AGP built-in Kotlin, Android 13+; use the checked-in Gradle wrapper with JDK 21 and JVM 17 app bytecode. Versions are in `gradle/libs.versions.toml` and `app/build.gradle.kts`.
- Run the full both-flavor CI command from [CONTRIBUTING](CONTRIBUTING.md) before proposing a merge. Report checks actually run and any device/network/toolchain limits.
- The `skin` dimension selects `material` or `nothing`; shared release ID is `com.gregmking.modemade.music`, debug IDs include the skin. Keep storage and backend behavior identical for future signed release style switching. No release signing/versioning/publishing without a separate request.
- Shared Modemade UI uses a public gitlink and Gradle composite build with explicit module substitution; always initialize it via `git submodule update --init --recursive`. Each flavor ships only its own design renderer and common API. Keep UI contracts free of app-specific state, services and database logic. Use shared app state/actions and skin-specific renderers only as needed; no duplicate media player or feature implementations.
- Reuse proven local media and playback logic thoughtfully from [Refrain v1.9.3](https://github.com/gregmking/Refrain/tree/v1.9.3), preserving attribution and tests. Its repository, app ID and live user data are out of scope.
- When porting scanning, preserve folder choices during media loss, distinguish a failed query from an empty library and keep expensive I/O off the main thread. Do not guess ambiguous portable identities; preserve unresolved references, volume-aware paths, backup idempotence and user data during scans/migrations.
- When porting playback, preserve one Media3 service/session as the source of truth; queue, audio focus, paused restoration, Bluetooth and external controls must use the same routes. Do not create a UI-owned player.
- Treat media tags, imports, external intents and future remote metadata as untrusted. No accounts, ads, streaming service or telemetry. LRCLIB is optional, off by default and consent is device-local; no other network use. Treat exported media/Auto/file surfaces, widget actions and transient URI grants as security-sensitive; do not persist nonindexed external media. Document and review any permission, storage, backup or network change; keep secrets and local signing files out of Git. No proprietary Nothing resources.
- Keep translations in string resources and verify accessibility/semantics, light/dark, responsive widths, pseudolocales and font scaling. Add regression tests and review actual changes against their base.

The existing source root is `app/src/main/java/com/gregmking/modemade/music/`; tests mirror it. See [CONTRIBUTING](CONTRIBUTING.md) for build commands. Each meaningful feature addition should update the parity checklist.

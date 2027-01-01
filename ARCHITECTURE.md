# Architecture and foundation decisions

This records the architecture and project boundaries; see the parity checklist for implemented versus deferred features.

## Repository and dependency boundaries

Modemade Music, Modemade Podcasts and [Modemade UI](https://github.com/gregmking/modemade-ui) are three independent repositories with fresh histories and independently installable apps. The apps started from Refrain and Earnest, whose repositories have since been deleted.

The app owns application composition, permissions, feature state/actions, Android lifecycle, library indexing and persistence, settings, and playback. The UI library owns semantic design tokens, reusable composable controls, and separate Material 3 Expressive, Nothing OS-inspired and One UI-inspired implementations. A design contract accepts display state and callbacks, not repositories, MediaStore cursors, Media3 players, or ViewModels owned by the app. Do not force distinct feature layouts into a universal abstraction; use narrowly scoped skin renderers only when the same feature requires meaningfully different layout.

`checkSkinIsolation` fails the build when Nothing or One UI pulls in Material, or when `src/main` asks which skin it is in. The Glyph Matrix on the back of a Nothing Phone (3) can show the sleep timer, or how long is left. It is only in a Nothing build made with Nothing's own kit, which isn't in this repository; `modemade-ui/docs/glyph-matrix.md` has the steps. That build asks for one more permission, the phone maker's own for the lights. Nothing leaves the phone.

The shared UI integration pins a public Modemade UI commit via the `modemade-ui` Git submodule and Gradle composite build, with explicit module substitution for design-api, design-material, design-nothing, design-oneui and common. The app's common sources depend on the neutral API; each flavor has a flavor-only `SelectedSkin` and links only its implementation. Material-specific screen compositions and direct Material dependencies stay in Material flavor sources. No debug package includes another renderer's resources. Do not add a floating branch dependency, private registry, empty submodule, or temporary copies. CI validates the actual runtime dependency graph and packaged notices.

## App build and state boundaries

- The Gradle `skin` flavor dimension selects exactly one implementation at build time, without changing core logic.
- All production flavors use `com.gregmking.modemade.music`; test flavors use distinct IDs so all may be evaluated on one device. A future signed in-place flavor switch requires the same signer, compatible version and app data schema. The design is selected by APK; there is no runtime skin selector.
- The fresh app has no path into the private data of Refrain. Portable backup/import is user-initiated; no direct access to Refrain private storage or implicit migration.
- Keep per-app domain and persistence separate from the shared UI package. A single Media3 playback service/session owns playback; one repository/database owns library state. Feature UI emits actions and renders observable state.
- Retain the proven Refrain scanner, identity resolution, queue, storage and user-data invariants and regression coverage. Confirm behavior with tests rather than assuming a copy is correct.
- Build dependency declarations use the known stable project baseline from Refrain v1.9.3; dependencies are declared for implemented features and their tests, with no Material renderer dependence in Nothing or One UI.

## Design and licensing

The Nothing- and One UI-inspired variants are independent implementations, not officially affiliated. No proprietary OEM assets or fonts, and do not include even otherwise open fonts without reviewing their redistribution terms. Preserve copyright and license notices of reused code and assets. No customer secrets, original signing config, or private local files may be copied.

## Milestones

1. Scaffold, flavor configuration, project documentation and build gates.
2. Shared UI contracts and a Material implementation, followed by the Nothing-inspired implementation and showcase.
3. Music vertical slice: local media, library and Now Playing across every skin, with functioning track selection, queue and playback controls.
4. Source-backed feature parity across every skin; independent reviews and host, build and emulator checks.
5. Remaining physical-device, accessibility, upgrade and release signing/publishing validation before production publication.

See [the parity checklist](docs/feature-parity.md) for source scope and validation still required.

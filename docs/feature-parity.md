# Refrain feature parity plan

Reference: [Refrain v1.9.3](https://github.com/gregmking/Refrain/tree/v1.9.3), commit `711d7d3b56832b8f6f97a116242ef65b163a1960`. Existing Refrain and its user data remain independent. Items distinguish implementation scope from verification. Actual device behavior and full parity remain outstanding.

## Initial vertical slice (source complete; both-flavor host/CI verification completed)

- [x] Port local music permissions and MediaStore scan pipeline; incremental indexing, changed/missing media handling, volume-aware content URIs and folder selection preservation.
- [x] Establish library data model, persistence and observable state; browse songs/artists/albums and select a playable track.
- [x] Media3 playback session, active track/queue and track selection, play/pause, seeking, queue transitions, audio focus and media notification; preserve paused restoration.
- [x] Library and Now Playing (including shared mini-player and controls) in both design flavors; shared actions, not duplicate state.
- [x] Source regression tests for scanning, identity, queue, search bounds, terminal playback controls and both-skin host rendering; CI runs both debug test suites and release lint/build.
- [ ] Actual physical-device playback/background, MediaStore/SD removal/replug, TalkBack and same-signer release upgrade/skin-switch storage compatibility before signed publication.

## Follow-on parity candidate (source implemented; full integrated CI, independent audits and device tests required)

- [ ] Library search, genres/folders, sort options, permission/onboarding and storage edge cases. Initial local search, folder setup and sort actions are present; full genres/folder browse and edge-case verification remain.
- [ ] Likes, playlists, multi-select search, queue insertion/reorder, Recent tracks, swipes and volume-aware M3U import/export; reject ambiguous or nonmatching paths. Initial liked views and queue controls are present; full workflows remain.
- [ ] Listening history, stats, yearly Recap and explicit share; no off-device telemetry.
- [ ] Portable backup/restore (songs missing, moved, duplicated, changed duration, unresolved references, idempotent re-import) and database migration tests; never wipe user-owned data for a schema change.
- [ ] Album artwork and optional online lyrics lookup (embedded preference, conservative identity matching and verified cache behavior); explicit privacy controls.
- [ ] Gapless playback, optional crossfade/ReplayGain, sleep timer, external audio intents and session resume.
- [ ] Android Auto, Bluetooth/lock screen controls, widget and adaptive tablet/foldable/landscape layouts.
- [ ] Light/dark, optional dynamic color where the skin supports it, themed icon, gestures, translations and accessibility.
- [ ] Release-specific signing, packaging/store metadata, legal notices and documented migration path.

When a requirement changes, explain why rather than silently dropping a regression or claiming parity.

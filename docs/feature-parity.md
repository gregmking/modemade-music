# Refrain feature parity scope

Reference: Refrain v1.9.3, commit `711d7d3b56832b8f6f97a116242ef65b163a1960`. Refrain's repository has since been deleted; its app and user data stay separate from this one. Items distinguish implementation scope from verification. Actual device behavior and full parity remain outstanding.

## Initial vertical slice (source complete; both-flavor host/CI verification completed)

- [x] Port local music permissions and MediaStore scan pipeline; incremental indexing, changed/missing media handling, volume-aware content URIs and folder selection preservation.
- [x] Establish library data model, persistence and observable state; browse songs/artists/albums and select a playable track.
- [x] Media3 playback session, active track/queue and track selection, play/pause, seeking, queue transitions, audio focus and media notification; preserve paused restoration.
- [x] Library and Now Playing (including shared mini-player and controls) in every design flavor; shared actions, not duplicate state.
- [x] One message at a time, drawn once by whatever is in front, and announced; Undo stays long enough to use.
- [x] Now Playing opens over the library, which keeps its scroll and open pages: drag down or flick to close, predictive back, and Up next and the sleep timer stay open through rotation. Synced lyrics keep the current line a quarter of the way down.
- [x] In Now Playing the song's name opens its album, scrolled to the song when it is not in view, and the artist's name opens the artist. Go to album in the song menu does the same.
- [x] Source regression tests for scanning, identity, queue, search bounds, terminal playback controls and host rendering in every skin; CI runs lint, every skin's tests and debug builds, and the release check builds the releases.
- [x] Now Playing is composed by each skin from the same parts. Pixel: the cover fills the top and gives way into a field of its own color that drifts while music plays, and an even wave shows how far the song is. Nothing: the cover beside its facts, the time at full size, and a strip of dots for loudness with a red mark at now. One UI: the cover on a page lit in its color, with Up next and lyrics opening in its place. Loudness comes from the samples the app already decodes; it needs no microphone access and is never saved. Short, narrow, wide and large-text windows use one shared layout.
- [x] A song without a picture gets a cover made up from its album's title, always the same one.
- [x] Swiped rows pull their neighbours and spring back or leave, as in Refrain; the mini player follows the finger. In Nothing, pages run behind one frosted dock.
- [x] Pages move the skin's way and follow the back gesture. An open page keeps its scroll. The tabs show at the top of the library and beside a list on wide screens.
- [x] The library shows albums played lately (Pixel), or a wall of covers with a count (Nothing), or plain covers (One UI). Long lists have an index down the side. Search leads with songs, then shows faces and covers, counted lines, or lines with covers.
- [x] Search keeps its last results while the next load, folder setup shows what was found, and the playing-from label opens its page.
- [ ] Actual physical-device playback/background, MediaStore/SD removal/replug, TalkBack and same-signer release upgrade/skin-switch storage compatibility before signed publication.
- [x] Each look has its own app icon, themed too, and records its own startup profile.

## Follow-on parity candidate (source implementation; integrated and physical-device validation tracked separately)

- [x] Library search, genres/folders, sort options, permission/onboarding and storage edge-case handling.
- [x] Likes, playlists, multi-select search, queue insertion/reorder, saving the queue as a playlist, Recent tracks, swipes and volume-aware M3U import/export; reject ambiguous or nonmatching paths. A file exported from Liked songs imports back into Liked songs.
- [x] Listening history, stats, yearly Recap and explicit share; no off-device telemetry. Recap is a full-screen story told in up to six pages: the year, top artist, album, song and hour, and a picture to share. Each look draws the pages its own way from the same story.
- [x] Portable backup/restore (songs missing, moved, duplicated, changed duration, unresolved references, idempotent re-import) and database migration tests; never wipe user-owned data for a schema change.
- [x] Album artwork and optional online lyrics lookup (embedded preference, conservative identity matching and verified cache behavior); explicit privacy controls.
- [x] Gapless playback, optional crossfade/ReplayGain, sleep timer, external audio intents and session resume.
- [x] The home screen widget has eight sizes, from 2×1 to 4×4. Each look lays them out and draws the cover, progress and time; what they show and what their buttons do is shared. One UI's have no Like. Progress moves every few seconds while the screen is on. With nothing playing, Play shuffles all songs.
- [x] A second widget, Jump back in, has the last three albums played, and a tap plays one.
- [x] The launcher says Music. The full name stays in the app's settings and notices.
- [ ] Glyph Matrix on a Nothing Phone (3): written and compiled against a stand-in, off until the owner adds Nothing's kit, not tried on a phone. See `modemade-ui/docs/glyph-matrix.md`.
- [x] Android Auto, Bluetooth/lock screen controls, widget and adaptive tablet/foldable/landscape layouts.
- [x] Light/dark, optional dynamic color where the skin supports it, themed icon, gestures, translations and accessibility.
- [ ] Physical-device feature verification, including equalizer/ReplayGain/audio focus/crossfade, Bluetooth/headset, Android Auto/Assistant, external file grants, widget/shortcut, SAF imports and sharing, storage removal, adaptive layouts, TalkBack, system haptics and same-signer flavor upgrade. An unsigned CI build, host render and emulator smoke do not establish those outcomes.
- [x] Releases on GitHub with every look signed by the same key, and their legal notices.
- [ ] Store metadata and a documented migration path.

When a requirement changes, explain why rather than silently dropping a regression or claiming parity.

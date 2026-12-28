# Music parity data port

Adapted from Greg King's MIT-licensed [Refrain v1.9.3](https://github.com/gregmking/Refrain/tree/711d7d3b56832b8f6f97a116242ef65b163a1960).
Copyright (c) 2026 Greg King; see LICENSE. Source-derived tests use synthetic names, metadata and lyric fragments.
No music, artwork or lyric recordings are bundled.

- Listening history and statistics reuse the existing database and stable song identities.
- M3U/M3U8 import and export use the selected Storage Access Framework URI and existing volume-aware matcher.
- Backup export writes `modemade-music-backup` v1. Import accepts that marker and the v1 `refrain-backup` marker
  **only when the user chooses a file**. No old app files or storage are searched. Limits: 64 MiB plain UTF-8 JSON,
  250,000 combined retained list/settings entries, and a single complete document. An export outside
  those limits fails rather than creating an unreadable backup. M3U input is capped at 5 MiB. New backup paths preserve volume-qualified identity. An old relative path needs
  unique matching metadata; a same-relative-path copy on a different known volume is not a substitute for a missing card.
  Unknown/path-only legacy references remain unresolved rather than guessing; exact already-stored orphan identities remain idempotent.
- External file resolution retains the actual caller-granted local URI; only exact canonical MediaStore
  matches resolve to a library item. Display name and size do not establish identity.
- Lyrics use local file metadata and previously validated cached results first. Online lookup needs the
  user's explicit selection, while the lyrics screen is open, and the settings toggle. Optional LRCLIB
  lookup sends artist, title, album and duration over HTTPS. No account, audio upload, playback telemetry,
  or automatic lookup during listening. The UI must call `hide()` when closing the lyrics screen,
  and pass `allowOnline = true` only with actual user opt-in. Render `LyricsViewModel.presentation`
  only when its request matches the current song, preventing previous timed cues from driving a new seek.
  Found lyrics carry actual Embedded, Cached or Online provenance.

Integration requires AndroidX Media3 inspector (same version as Media3 playback), ACCESS_NETWORK_STATE and
INTERNET for optional lyrics, and disclosure in the privacy policy/settings. SAF document selection needs
no broad file access. A future device test should verify file grants across background playback, actual
local lyrics, network opt-out and retry cancellation; source tests cover parsing, matching and cache behavior.

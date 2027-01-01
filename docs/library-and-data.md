# Library, data and Android integration

Where this code came from, what it stores, and the limits it keeps. PRIVACY.md has the version for people who use the app.

## Source

The media scanner, Room models and migrations, folder choices, metadata grouping and matching, cover cache, user data, settings, presenters, playback features, manifest and backup rules are adapted from Greg King's MIT-licensed Refrain v1.9.3 (commit `711d7d3b56832b8f6f97a116242ef65b163a1960`). Copyright (c) 2026 Greg King; see LICENSE. The tests derived from it use made-up names, metadata and lyric fragments. No music, artwork or lyric recordings are bundled.

Music has its own package, settings and database. It never reads or migrates Refrain's data. The database keeps the source schema and migrations, with destructive fallback disabled. Some tables and preferences that no screen shows are kept on purpose, for library identity and migration.

## Library

- Scanning needs the audio permission, the only dangerous permission for the library. Folder choices survive a card being out for a while.
- Covers come from the song files, or from a `cover.jpg` or `folder.jpg` beside them. None are downloaded.
- Presenters know nothing about the skin. They expose typed state and actions by ID.
- Queue choices, moves and removals carry the identity and queue revision they were made against, so a stale tap does nothing.
- Deleting files goes through Android's own confirmation. Only its success for that request removes songs from the queue and refreshes the library.

## Backup, restore and playlists

- Backup and restore use a file the person picks. Backups are written as `modemade-music-backup` v2. Restore reads v1 and v2, also from files marked `refrain-backup`. No other app's files or storage are searched.
- Limits: 64 MiB of plain UTF-8 JSON, 250,000 list and settings entries together, and one complete document. A backup outside them fails instead of writing a file that can't be read back. M3U files can be up to 5 MiB.
- Paths keep the storage volume they are on. An old path without one needs unique matching metadata, and the same path on another known volume doesn't stand in for a missing card. Entries that can't be matched stay unresolved instead of being guessed.
- Android's own backup and phone-to-phone transfer include `datastore/settings.preferences_pb` and `backup/library.json.gz`, and nothing else: not device state, the media index, database, artwork, lyrics cache, queue or temporary file access.
- `LibrarySnapshot` writes the library file: a compressed backup file without settings, saved when the app leaves the screen, when music is paused and when playback's service ends. 100,000 listens take about 2.3 MB, against Android's 25 MB limit. A library past a backup file's limits leaves out its oldest listens.
- When Android puts the file back, `LibraryBackupAgent` leaves a mark in the no-backup folder, and the library is read from the file once, before the first scan. The app doesn't go by the file being there when it starts, because from Android 16 on it can be started for the restore itself, before the file is back. While the mark is there the file isn't overwritten. A restore that fails is tried on the next two starts, then given up; folder choices made here in the meantime stand.

## Lyrics

- Synced lyrics in the file come first, then synced lyrics from LRCLIB, saved or new, then plain lyrics in the file, then plain ones from LRCLIB.
- Online lookup is off by default. While it is on and the lyrics screen is open, it sends artist, title, album and duration to LRCLIB over HTTPS. Nothing is looked up while the screen is closed, so always call `hide()` when closing it.
- The choice to look online is kept in device state, so no backup carries it to another phone.
- Draw `LyricsViewModel.presentation` only when its request matches the current song.
- INTERNET and ACCESS_NETWORK_STATE are there only for this. Cleartext is disabled. There is no account, audio upload or playback telemetry.

## What other apps can reach

- The media session service and media button receiver are exported for system controls and Android Auto. The service checks who is calling.
- `ArtProvider` gives out only cached covers, and only to this app or a verified Auto caller.
- `OpenFileActivity` accepts only audio, and checks the read permission before playing. An opened file is played from the address it was given, isn't saved to the library or listening history, and a newer request cancels an older one. Only an exact MediaStore match counts as a library song; a matching name and size doesn't.
- Voice requests search the local library only.
- The Recap's `FileProvider` isn't exported. It shares only the private cache's `recap/` folder, for as long as the share lasts.
- The widgets' update receivers are exported for Android, and their action receiver is private.

VIBRATE is only in the Pixel version, for touch feedback that follows the phone's settings.

There is no wallpaper color setting on purpose: the Pixel version always follows the wallpaper, and the Nothing and One UI versions keep their own colors.

## Still to check on a phone

Turning online lyrics on and off, and restoring from Google's cloud backup and from a phone-to-phone transfer.

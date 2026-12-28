# Shared presentation for Music feature parity

The app-level presenters are independent of the skin and use the source-backed persistent repositories.
They expose live typed state for playlists (including unresolved/duplicate stored slots), smart lists,
genres, hierarchical folders, search, listening statistics and yearly recap, backup and M3U operations,
metadata and explicitly confirmed file deletion. Source-derived search/recap/date tests are ported
from Greg King's MIT-licensed Refrain v1.9.3 (copyright 2026, see LICENSE).

A SAF picker must supply the user-selected content URI. Import/export results are returned through
callbacks; the backup coordinator exposes activity and outcomes. Neither presenter reaches into Refrain's
private data. Share returns an Android chooser, and delete returns the OS confirmation PendingIntent;
only a successful ActivityResult for that request triggers removal from the playback queue and refresh.

Online lyrics are disabled by default and the setting does not transfer via backup. The shared
LyricsViewModel owns the open-screen request and per-view authorization; pass `allowOnline = true`
only if the user has locally opted in. Always call `hide()` on closure. Embedded and cached lyrics
remain available offline; no automatic lookup while listening. Metadata reads local indexed URI only.

Advanced playback commands delegate to the independently integrated PlayerConnection; no presenter
mutates a raw Media3 player. Actual playback and queue deletion/restore, SAF, and metadata require
device integration tests in addition to the source-derived regressions.

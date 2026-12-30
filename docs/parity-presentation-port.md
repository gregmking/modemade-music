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

Online lyrics are disabled by default and consent lives in excluded device_state storage.
It cannot transfer via manual or settings-only Android backup; an old restored settings value is discarded. The shared
LyricsViewModel owns the open-screen request and per-view authorization; pass `allowOnline = true`
only if the user has locally opted in. Always call `hide()` on closure. Embedded and cached lyrics
remain available offline; no automatic lookup while listening. Metadata reads local indexed URI only. Explicit external VIEW requests are resolved by the trusted
FileOpener and may play a temporary content grant without library permission. That mode exposes real
player transport only; it does not add a library item or persist the external queue/history. A newer
file request cancels an older lookup, and voice search goes through the service's local search command.
The dispatch receipt includes expected indexed ID or temporary URI and previous interaction revision;
it does not pretend that playback started before the service state confirms it. Queue selection, move,
and removal use captured identities and service revisions to reject stale UI edits. Wallpaper-color
preference is nullable by default so each skin supplies its own intended palette unless the user
explicitly overrides it. Only the Material flavor offers and applies it; the Nothing flavor always keeps
its own palette. This portable appearance setting carries in settings backup.

Advanced playback commands delegate to the independently integrated PlayerConnection (including exact stored playlist slot + expected ID validation); no presenter
mutates a raw Media3 player. Actual playback and queue deletion/restore, SAF, and metadata require
device integration tests in addition to the source-derived regressions.

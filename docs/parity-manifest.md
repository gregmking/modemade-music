# Music parity Android integration

Adapted from the MIT-licensed Refrain v1.9.3 manifest and settings-only backup rules
(copyright 2026 Greg King; see LICENSE). The manifest is only enabled with the actual
corresponding service, widget, external-file, lyrics, recap and settings implementations.

- Music/audio permission remains the only dangerous library permission. Media playback foreground
  service and wake lock support screen-off playback; VIBRATE supports system-governed skin haptics.
- INTERNET and ACCESS_NETWORK_STATE support explicitly opted-in LRCLIB lookups only. Cleartext is
  disabled. Device-local lyric consent is excluded from both manual and Android backup.
- Android system backup includes only `datastore/settings.preferences_pb`, not device state, media
  index, database, artwork, lyrics cache, listening history, playlists, or transient audio grants.
  Manual backup is a user-selected SAF operation with separately documented data/size limits.
- Exported MediaLibraryService/MediaSessionService and MediaButtonReceiver provide actual system
  controls and Android Auto. Caller ACL and permission-aware resumption are implemented in service.
  ArtProvider limits reads to this app UID or verified Auto system caller, and to actual cached art
  files; it grants no general URI access.
- Exported OpenFileActivity accepts only audio content (audio/* or application/ogg); the exact
  read grant or active indexed MediaStore permission is verified before dispatch. External media
  are transient, with no persistence or listening telemetry. Voice requests are local library searches.
- The recap share FileProvider is nonexported, uses `${applicationId}.share`, and permits temporary
  URI grants solely from the private cache `recap/` folder.
- Widget update receiver is exported for Android; the action receiver is private. Startup publishes package-local dynamic launcher shortcuts and an
  empty/no-private-data widget picker preview. No public playback
  action surfaces beyond the trusted media session and validated explicit file flow.

Device qualification still needs actual permission grant/revoke, notification controls, headset
resumption, Auto browse/art ACL, widget interaction, external grant lifecycle, recap share URI,
lyrics opt-in and Android settings-only restore. No broad external storage or telemetry permission.

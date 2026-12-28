# Privacy scope

Modemade Music is an independent, local-first audio player with no account, advertising, telemetry or streaming service. Android audio-media permission is requested to index local music. A local Room database and per-app files contain audio metadata/content URIs, folder choices, cover caches, favorites/playlists, playback/session state, listening history/statistics and preferences; actual media files stay in the user's media library. The media foreground service uses the platform media session/notification and wake lock for playback. The Material variant additionally uses the normal VIBRATE permission for signature touch feedback, following system touch-feedback policy; Nothing uses standard system feedback.

## Optional lyrics

Embedded/cached lyrics work locally. Online LRCLIB lookup is **off by default** and available only after explicit opt-in in Settings. When enabled, lookup sends a track's title, artist, album and duration to LRCLIB over HTTPS; no audio, personal files, credentials or extra music data are uploaded. INTERNET and ACCESS_NETWORK_STATE are declared for this optional feature; the latter distinguishes offline and missing lyrics/retry. Consent is stored in per-device settings, not carried in Android settings backup, and can be turned off. No online lookup is necessary to play music.

## Backup, sharing and external controls

Portable library backup/import and M3U import/export are user-initiated via Android's Storage Access Framework. User-created backups may contain listening and playlist metadata; choose their destination carefully. The Android platform backup/transfer rules additionally allow **only portable app settings** (`datastore/settings.preferences_pb`) subject to device/account backup settings, not library database, device-state preferences or consent, listening history, session, covers or media.

A user-initiated Recap share exposes only its generated recap image to the receiving app via a temporary Android URI grant; the private provider is restricted to the recap cache directory. External content audio opened via Android's file chooser uses the granted local content URI; temporary nonindexed files are not added to the library or persisted as a session/history item. Android Auto and system media controls communicate through the media session; cover access is restricted to verified car clients and requires audio permission. Home widgets and shortcuts use local session actions.

The original Refrain app, its ID and its private data remain separate. No signing credentials, personal media, accounts or analytics are part of the source project. This source-level privacy scope must be revisited if permissions/services change, before any public release.

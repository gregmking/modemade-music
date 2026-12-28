# Privacy scope (development vertical slice)

Modemade Music is an experimental local-first music app. The Stage 4 source includes Android media-library and playback permissions (`READ_MEDIA_AUDIO`, foreground media-playback service, and wake lock); library access must be granted before scanning. Local audio, tags, content URIs, folder choices, artwork caches, library and playlist metadata, listening/queue state and settings belong to the app's own data directory. The Media3 session controls local playback and the platform media notification. No audio, metadata, or personal data is sent off device in this vertical slice. The packaged manifest includes neither INTERNET nor ACCESS_NETWORK_STATE; the latter is explicitly removed from Media3's transitively merged manifest. Platform app backup is disabled.

The original Refrain app, its ID and its private data are separate. This stage does not implement user-data import from that app. Future portable backups explicitly belong to the user, and any optional network feature (lyrics, cast or similar) requires an intentional capability and privacy update rather than silently enabling network access.

No accounts, ads, telemetry, or streaming service. These are development builds, not a production privacy policy for later parity work; revise this document with implemented capabilities and permissions.

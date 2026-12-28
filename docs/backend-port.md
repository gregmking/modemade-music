# Music library origin and scope

The MediaStore scanner, Room models and migrations, folder choices, metadata grouping and matching,
cover-art cache, user-data repository, and settings persistence are adapted from Greg King's
MIT-licensed [Refrain v1.9.3 source](https://github.com/gregmking/Refrain/tree/711d7d3b56832b8f6f97a116242ef65b163a1960).
Copyright (c) 2026 Greg King; see the repository LICENSE. Regression tests are derived from the same revision.
The new app has its own package, settings and database; it neither accesses nor migrates Refrain's data.

The database keeps the source schema and migrations, with destructive fallback disabled.
MediaStore reads require the user's audio permission; folder choices remain persistent across
temporary storage loss. Covers are local extracted images, not downloaded from any service.
The neutral presentation maps library records into typed state and ID-based actions shared by both skins.

The service uses Android's media playback foreground service and wake-lock permission. This slice
does not ship a network client, external media provider, Android Auto, widgets, backup import,
online lyrics, or advanced playback/settings features. Retained internal tables and preferences
support existing library identity and migration invariants, not promises of those screens.

# Modemade Music

**A music player for the songs on your phone.**

Modemade Music plays the music files you own. It is free and open source, and it works offline.

[![Latest release](https://img.shields.io/github/v/release/gregmking/modemade-music?style=flat-square&label=release&color=3DDC84)](https://github.com/gregmking/modemade-music/releases/latest) [![Android 13+](https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square)](#get-the-app) [![MIT license](https://img.shields.io/badge/license-MIT-222222?style=flat-square)](LICENSE) [![Build status](https://github.com/gregmking/modemade-music/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/gregmking/modemade-music/actions/workflows/ci.yml)

## Three looks

Every release comes in three versions with the same features. One follows Google's Material 3 Expressive design for Pixel phones, one is made for Nothing phones, and one follows Samsung's One UI. Each of them runs on any phone with Android 13 or newer.

### Pixel

<img src="docs/readme/pixel-player.png" width="240" alt="Player in the Pixel look, with the album cover and large playback buttons"> <img src="docs/readme/pixel-album.png" width="240" alt="Album page in the Pixel look"> <img src="docs/readme/pixel-listening.png" width="240" alt="Listening statistics in the Pixel look">

### Nothing

<img src="docs/readme/nothing-player.png" width="240" alt="Player in the Nothing look, with the time in large dots"> <img src="docs/readme/nothing-album.png" width="240" alt="Album page in the Nothing look"> <img src="docs/readme/nothing-listening.png" width="240" alt="Listening statistics in the Nothing look">

### One UI

<img src="docs/readme/oneui-player.png" width="240" alt="Player in the One UI look"> <img src="docs/readme/oneui-album.png" width="240" alt="Album page in the One UI look"> <img src="docs/readme/oneui-albums.png" width="240" alt="Albums in the One UI look">

*The music and covers shown are examples.*

## Features

- Browse by album, artist, song, genre or folder
- Make playlists, like songs and change the queue
- Gapless playback, crossfade, an equalizer and a sleep timer
- Lyrics from your files, or synced lyrics from LRCLIB if you turn them on
- Listening history, statistics and a yearly recap
- Home screen widgets for what is playing and the albums you played last
- Playlist import and export as M3U, and library backups

## Get the app

1. Open the [latest release](https://github.com/gregmking/modemade-music/releases/latest).
2. Download the file ending in `Pixel.apk`, `Nothing.apk` or `OneUI.apk`.
3. Open it on your phone and allow the install if Android asks.

Modemade Music needs Android 13 or newer.

You can switch looks at any time by installing another file over the one you have. Your library data and settings stay.

## Privacy

There are no accounts, ads or analytics. Your music is played from your phone. If you turn on online lyrics, a song's details are sent to LRCLIB when you open its lyrics. See the [privacy notes](PRIVACY.md).

## Build it yourself

```sh
git clone --recurse-submodules https://github.com/gregmking/modemade-music.git
cd modemade-music
./gradlew :app:installMaterialDebug :app:installNothingDebug :app:installOneuiDebug
```

This needs JDK 21 and Android SDK 37.2. `material` is the Pixel look. The [contributing guide](CONTRIBUTING.md) covers setup, tests and pull requests.

## More from Modemade

[Music](https://github.com/gregmking/modemade-music) · [Podcasts](https://github.com/gregmking/modemade-podcasts) · [Voice](https://github.com/gregmking/modemade-voice) · [Search](https://github.com/gregmking/modemade-search) · [Reader](https://github.com/gregmking/modemade-reader) · [Shared design system](https://github.com/gregmking/modemade-ui)

[MIT license](LICENSE) · [Third-party notices](NOTICE.md) · Not affiliated with Google, Nothing or Samsung.

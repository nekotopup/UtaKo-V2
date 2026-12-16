<div align="center">

<img src=".github/assets/banner.jpg" alt="Utako: Ads are for someone else. Music for your ears. An ad-free music player for Android, Linux and Windows" width="100%">

[![Download the latest release](https://img.shields.io/badge/download-latest-FF8A3D?style=for-the-badge&labelColor=2B1408)](../../releases/latest)
[![Android 7 or newer, Linux, Windows](https://img.shields.io/badge/Android%207%2B%20%C2%B7%20Linux%20%C2%B7%20Windows-FF8A3D?style=for-the-badge&labelColor=2B1408)](#download)
[![GPL-3.0 license](https://img.shields.io/badge/license-GPL--3.0-FF8A3D?style=for-the-badge&labelColor=2B1408)](LICENSE)

[**Website**](https://alnyz.github.io/spotifry/) · [**Download**](#download) · [**Features**](#features) · [**Disclaimer**](#disclaimer) · [**Build**](#build) · [**Discord**](https://discord.gg/vUT5kWmkgX)

</div>

> [!IMPORTANT]
> Utako is not affiliated with or endorsed by YouTube, Google, Spotify, JioSaavn or Monochrome. Songs come from YouTube through [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor), fetched by your phone or computer itself. Two optional switches in Settings add other sources: 320 kbps reads JioSaavn's website and Lossless reads Monochrome's server, for songs they also have. There is no Utako server in between.

<p align="center"><img src=".github/assets/desktop-home.jpg" alt="Utako on Linux: the Home page with your rotation, recently played songs and the player bar" width="100%"></p>

---

<h2 align="center"><a id="features"></a>Features</h2>

| Feature | Description |
|---|---|
| Search and play | Songs, music videos, albums, artists or playlists from YouTube. The top results are prepared while you look, so a tap starts the song in under a second. |
| Artists and albums | An artist's songs and albums on one page. Play a full album or save it as a playlist. |
| Music on your phone | Plays the music files already on your phone, in Saved and in search. Short clips, WAV files, voice notes, recordings and ringtones are left out. A switch in Settings brings them back. |
| Equalizer | Ready-made sounds, or draw your own curve on a graph. A live view of the music moves behind it. |
| Crossfade | Songs overlap for 2 to 12 seconds. If both have a clear, similar beat, they line up on it, and the first 3 seconds or so of the next song are skipped to make that work. |
| Speed and pitch | Set each one separately. Kept for every song. |
| Same loudness | Quiet songs are turned up, loud ones down. |
| Skip silence | Jumps over long silent intros and endings. |
| Trim | Cut the start and end of a song yourself. Talking at the start and end of music videos is cut automatically, using [SponsorBlock](https://sponsor.ajay.app)'s shared list. |
| Sleep timer | Fades the music out and stops after a set time or at the end of the song. |
| Offline | Save songs to the phone. Recently played songs replay without using data (up to 1 GB by default; Settings lets you pick 512 MB to 5 GB, or no limit). |
| Playlists | Search, sort, reorder by hand or shuffle. Songs already in a playlist carry a small mark. A public Spotify playlist can be imported from its link. |
| Queue | Drag to reorder, swipe to remove. Shuffle spreads artists out, and smart shuffle mixes in similar songs. |
| Share | Send a song or playlist as a link, a list or a picture. |
| Lyrics | Word by word as they are sung when [BetterLyrics](https://github.com/better-lyrics/better-lyrics) has the song, otherwise line by line from [LRCLIB](https://lrclib.net). Now playing shows the previous, current and next line. Tap them to open all the lyrics. |
| Background playback | Keeps playing with the screen off. Control it from the lock screen, the notification or a home screen widget. When the queue ends, similar songs play. A song that can't play is skipped right away. |
| Audio output | **Sound & playback → Audio engine → Off** uses the platform's default output, not mute: Android AudioTrack on Android, automatic mpv output on Windows. Android's dropdown also offers a USB mixer preference on Android 14+, Oboe Exclusive on Android 8+, and USB direct on compatible USB hosts. Windows also offers DirectSound and WinMM through OpenAL Soft, plus WDM-KS for direct playback on supported drivers. Windows output changes require restarting Utako. |
| Discord status | Your Discord profile shows the song you are playing. Off until you turn it on. On a computer: Settings, with the Discord app open. On a phone: Connect Discord in Settings. The phone way is unofficial: it can stop working, and Discord could act against accounts that use it. |
| Data saver | Lower quality on mobile data. Wi-Fi stays at high quality. |
| 320 kbps from JioSaavn | Off by default, switch in Settings. If JioSaavn has the song (matched by title, artist and length), it plays at 320 kbps instead of YouTube's roughly 160 kbps. Unofficial: it reads JioSaavn's public website, has mostly Indian music, and may not work outside India. Without a sure match, the song plays from YouTube. |
| Lossless (Monochrome) | Off by default, switch in Settings. If Monochrome has the song (matched by title, artist and length), it plays as lossless FLAC, which uses 5 to 10 times the data. Unofficial: the server isn't ours and can stop working any day. Without a sure match, the song plays from YouTube. Now playing says Lossless or Hi-Res Lossless, and tapping that label shows the path the sound takes. |
| Your rotation | Your minutes, plays, songs, artists and days, your top songs and artists, and a calendar of the days you played. It stays on your device. |
| Backup | Saves your playlists, saved songs list, history, listening, settings and trims into one `.zip`. Restore it on a new phone or after a reinstall. The audio files are not in it, so saved songs download again. |
| Look | Light, dark or follow the phone, pure black, and any accent colour, including your wallpaper's. |
| Updates | The app tells you when a new version is out and installs it. |
| Error log | Settings → About → Copy error log copies the last problems, with your app and Android version, to paste into a bug report. It is kept only on your phone and never sent anywhere. |

---

<h2 align="center"><a id="download"></a>Download</h2>

### Android

1. On your phone, open [Releases](../../releases) and download the newest `utako-x.y.z.apk`.
2. Open the file. Android asks whether your browser or file manager may install apps. Allow it once.
3. After that the app tells you when an update is out and installs it. Your songs and playlists stay.

Needs Android 7 or newer.

### Linux and Windows

On [Releases](../../releases), pick the newest one named **Utako desktop**.

- **Linux:** download `Utako-x.y.z-x86_64.AppImage`, make it executable (`chmod +x`) and open it. It needs `mpv` and `ffmpeg` installed.
- **Windows:** download the `.msi` and run it. I don't have a Windows PC myself; each version is built and started on a Windows machine on GitHub with all tests passing.

The desktop app looks like the phone app. It has Your rotation, lyrics and the sound settings, restores a phone backup, and updates itself from Settings.

> [!NOTE]
> YouTube changes its site from time to time. When that breaks search or playback, it stays broken until NewPipe Extractor is fixed and a new Utako release comes out.

---

<h2 align="center"><a id="disclaimer"></a>Disclaimer</h2>

- **Free and non-commercial.** Utako is open-source software for personal use and learning. It makes no money: no ads, no paid features, no subscriptions, no donation requests in the app.
- **A client, not a service.** It shows content that YouTube and YouTube Music already make public, much like a web browser does. With the 320 kbps or Lossless switch on, it also reads JioSaavn's or Monochrome's public servers. Everything runs on your device, and the app collects no account or personal data.
- **No hosting.** Utako does not host, upload or share any music or video. Songs stream from YouTube's servers (or JioSaavn's or Monochrome's, if you turn those switches on) and belong to their copyright owners. Songs you save, and songs kept for quick replay, stay on your own device.
- **Support the artists.** If you can, subscribe to [YouTube Music Premium](https://www.youtube.com/musicpremium) or [Spotify Premium](https://www.spotify.com/premium/), buy their music or go to their shows. Utako is a hobby project and doesn't replace any of that.
- **No affiliation.** Not affiliated with, funded, authorized or endorsed by YouTube, Google LLC, Spotify AB, Apple, JioSaavn, Monochrome, BetterLyrics, SimpMusic, Deezer, NetEase, LRCLIB, SponsorBlock, or any of their affiliates. All trademarks belong to their owners.
- **As is.** Utako comes without warranty of any kind, as the [GPL-3.0 license](LICENSE) says. You are responsible for how you use it, for following the terms of the services it connects to, and for the laws of your country.

---

## Build

Android builds use JDK 21, SDK 36, NDK `28.2.13676358` and CMake `3.22.1`. Install the native tools with Android Studio's SDK Manager. For account sync, apply [all Supabase migrations](supabase/migrations) in number order.

For Windows, build the WDM-KS helper with CMake and the Visual Studio C++ tools. The Windows workflow packages it alongside mpv. For `:desktop:run`, add `desktop/app-resources/windows` to `PATH`.

```powershell
cmake -S desktop/src/windows -B desktop/build/ks -A x64
cmake --build desktop/build/ks --config Release --target utako-ks
cmake --install desktop/build/ks --config Release --prefix desktop/app-resources/windows
```

Turn down your amplifier before testing direct output. Android USB direct and Windows WDM-KS start at 5% software volume. Android USB direct accepts compatible mono or stereo 16-bit PCM. UAC2 requires an already matching device clock. WDM-KS requires a stereo driver that accepts the track rate. Quit and reopen Utako to apply Windows output changes.

```sh
./gradlew assembleRelease              # Android APK
./gradlew :desktop:run                 # desktop app (needs mpv)
```

Local builds without a release key fall back to your debug key. Release credentials are read from `~/keys/utako-keystore.properties` (or the legacy `~/keys/spotifry-keystore.properties`) and never go into this repository. The properties are `storeFile`, `storeType` (`PKCS12` or `JKS`, default `JKS`), `storePassword`, `keyAlias`, and `keyPassword`.

On `main`, the Android workflow builds only a signed release APK, verifies its certificate against the keystore, and uploads `utako-release-apk`. It requires repository Actions secrets `ANDROID_KEYSTORE_BASE64` (Base64-encoded PKCS12 file), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. Pull requests and manual runs on other branches build a debug APK. CI passes `-PrequireReleaseSigning=true` on `main`, so missing credentials fail the build. Back up the keystore and credentials outside Git. Future APK updates need the same signing key.

## Credits

- [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0) for reading YouTube
- [Media3 / ExoPlayer](https://github.com/androidx/media) for playback and [Google Oboe](https://github.com/google/oboe) for optional exclusive output
- [PortAudio](https://github.com/PortAudio/portaudio) for Windows Kernel Streaming
- [BetterLyrics](https://github.com/better-lyrics/better-lyrics) for word-timed lyrics
- [LRCLIB](https://lrclib.net) for lyrics
- [SimpMusic Lyrics](https://lyrics.simpmusic.org) by [maxrave-dev](https://github.com/maxrave-dev/SimpMusic)
- [Deezer](https://www.deezer.com) and [NetEase Cloud Music](https://music.163.com) for word-timed lyrics, only when you leave their switches on: Utako reads their public pages unofficially and is not affiliated with them
- [SponsorBlock](https://sponsor.ajay.app) for the parts of music videos that aren't music
- [JioSaavn](https://www.jiosaavn.com), only if you turn on the 320 kbps switch: Utako reads its public website, unofficially, and is not affiliated with it
- [Monochrome](https://monochrome.st), only if you turn on the Lossless switch: Utako reads its track server, unofficially, and is not affiliated with it
- [MusicBrainz](https://musicbrainz.org) for song years
- [Haze](https://github.com/chrisbanes/haze) for the glass effect
- [Mochy Music](https://github.com/realidkroo/Mochy-Music) (GPL-3.0), which the equalizer page and filters and the beat analysis were adapted from (see `licenses/`)
- [AutoEq](https://github.com/jaakkopasanen/AutoEq) (MIT), whose headphone measurements the Headphone tab on the equalizer page reads
- [Albert Sans](https://github.com/usted/Albert-Sans) font (SIL Open Font License, see `licenses/`)
- [Bodoni Moda](https://github.com/indestructible-type/Bodoni) font, for your name on the first-launch name page (SIL Open Font License, see `licenses/`)

## License

GPL-3.0, see [LICENSE](LICENSE). Utako is GPL-3.0 because NewPipe Extractor, which it uses, is GPL-3.0.

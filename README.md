![Next player banner](nextplayer/fastlane/metadata/android/en-US/images/tvBanner.png)

# Next Player

[![Pre-release](https://img.shields.io/github/v/release/divudon21/Next-player-revanced?include_prereleases&sort=semver&label=Pre-release&color=D29922&labelColor=24292F&logo=github&logoColor=F0B429&style=for-the-badge)](https://github.com/divudon21/Next-player-revanced/releases?q=prerelease%3Atrue)
[![Latest Release](https://img.shields.io/github/v/release/divudon21/Next-player-revanced?label=Latest&color=238636&labelColor=24292F&logo=github&style=for-the-badge)](https://github.com/divudon21/Next-player-revanced/releases/latest)
[![All Releases](https://img.shields.io/badge/Releases-Browse%20All-1F6FEB?labelColor=24292F&logo=github&style=for-the-badge)](https://github.com/divudon21/Next-player-revanced/releases)

## Releases

- **[Pre-release (Beta) Builds](https://github.com/divudon21/Next-player-revanced/releases?q=prerelease%3Atrue)** — Opens the GitHub Pre-releases section ([`v1.0.1-beta.1`](https://github.com/divudon21/Next-player-revanced/releases/tag/v1.0.1-beta.1)) with beta APK downloads.
- **[Latest Stable Release](https://github.com/divudon21/Next-player-revanced/releases/latest)** — Opens the stable release ([`v1.0.0`](https://github.com/divudon21/Next-player-revanced/releases/tag/v1.0.0)).

## Player intent API

Next Player supports MX Player-compatible VIEW intents, with additional playback
speed and direct background-play options. See the [Player intent API reference](nextplayer/PLAYER_API.md)
for integration examples, supported extras, URI permissions, playback results,
and compatibility details.

## Supported formats

- **Video**: H.263, H.264 AVC (Baseline Profile; Main Profile on Android 6+), H.265 HEVC, MPEG-4 SP, VP8, VP9, AV1
    - Support depends on Android device
- **Audio**: Vorbis, Opus, FLAC, ALAC, PCM/WAVE (μ-law, A-law), MP1, MP2, MP3, AMR (NB, WB), AAC (LC, ELD, HE; xHE on Android 9+), AC-3, E-AC-3, DTS,
  DTS-HD, TrueHD
    - Support provided by ExoPlayer FFmpeg extension
- **Subtitles**: SRT, SSA, ASS, TTML, VTT, DVB
    - SSA/ASS has limited styling support see [this issue](https://github.com/google/ExoPlayer/issues/8435)

## Features

- Native Android app with simple and easy-to-use interface
- Completely free and open source and without any ads or excessive permissions
- Software decoders for h264 and hevc
- Audio/Subtitle track selection
- Vertical swipe to change brightness (left) / volume (right)
- Horizontal swipe to seek through video
- [Material 3 (You)](https://m3.material.io/) support
- Media picker with tree, folder and file view modes
- Play videos from url
- Play videos from storage access framework (Android Document picker)
- Control playback speed
- External Subtitle support
- Zoom gesture
- Picture-in-picture mode
- Background playback
- Android TV version
- Search Functionality
- Subtitle delay
- Network storage support (SMB/FTP/SFTP/WebDAV)

## Planned Features

- External Audio support
- Online subtitles download

## Contributing

Contributions are welcome!
## Credits

### Open Source Projects

- [Findroid](https://github.com/jarnedemeulemeester/findroid)
- [Just (Video) Player](https://github.com/moneytoo/Player)
- [LibreTube](https://github.com/libre-tube/LibreTube)
- [ReadYou](https://github.com/Ashinch/ReadYou)
- [Seal](https://github.com/JunkFood02/Seal)

## License

Next Player is licensed under the GNU General Public License v3.0. See the [LICENSE](nextplayer/LICENSE) file for more information.

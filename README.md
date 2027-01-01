# Wavecast

A free podcast player for Android 8.0 and later, built with Material 3 Expressive.

**[Download Wavecast 1.4 APK](https://github.com/ksisodiya90/Wavecast/releases/download/v1.4/Wavecast-1.4.apk)** · [Release notes and checksum](https://github.com/ksisodiya90/Wavecast/releases/tag/v1.4)

| Home | Dark mode | Settings |
|:---:|:---:|:---:|
| ![Home grid](Home.png) | ![Dark home](Dark.png) | ![Playback and motion preferences](Settings.png) |

Switch between a two-row grid, a shelf and a list on Home. Choose System, Light or Dark, an optional pure-black background and five accents. Tap the gear to customize motion, the featured card, queue autoplay, silence skipping and double-tap seek time.

| Mini-player | Now playing | Podcast |
|:---:|:---:|:---:|
| ![Mini-player](Mini-player.png) | ![Player controls](Player.png) | ![Show details](Show.png) |

Swipe down on the cover to minimize or up from the mini-player to expand. Double-tap either side to seek. Follow RSS podcasts, queue episodes, listen offline, save bookmarks and adjust speed per show. Explore chapters or tap a timed transcript line to jump to the audio. Generate offline English transcripts from downloads.

Search Apple Podcasts, Podverse or fyyd. Offline English transcription adapts to available memory and processors.

## From video to podcast audio

Share or paste a YouTube or YouTube Music episode link. Wavecast looks up the title through YouTube and searches Apple Podcasts for separately published audio editions. Check the show, title and date, then tap Play audio for the native player, background listening and mini-player. Bookmark a match to reuse it. Editions may differ.

<img src="Match.png" width="260" alt="Choosing an audio edition">

## External audio playback

Wavecast can receive progressive HTTPS audio streams from an external player intent. In NewPipe enable **Use external audio player**, start background audio and select Wavecast. The episode link screen also offers **Open in NewPipe** for the standard NewPipe package. A separate NewPipe installation is required for this route. No extractor is bundled.

The native mini-player and Android background controls work while the stream is playable. Temporary links expire and may require reopening in the source app. This mode does not support offline downloads or transcription. NewPipe’s ability to supply a working stream varies by video and device.

[Build from source](BUILDING.md)

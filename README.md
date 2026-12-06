# Nova Player

A video, music and audiobook player for Android, written in Kotlin with Jetpack Compose and Media3 (ExoPlayer) plus FFmpeg audio decoders.

The interface is in Russian. Dark theme with a green accent by default; light theme and Material You are optional.

![Audiobooks: library, player, chapters and sleep timer](docs/screenshot-audiobooks.png)

## Download

Grab the signed APK from [Releases](../../releases/latest). Android 8.0 (API 26) or newer.

## Features

**Video**
- Plays almost anything: MKV, MP4, AVI, WebM, TS and more; AC3 / E-AC3 / DTS / TrueHD audio through the bundled FFmpeg decoder
- HLS, DASH and RTSP streams by URL; opens files shared from other apps
- HW / HW+ / SW decoders, switchable on the fly, with automatic fallback
- Gestures: brightness, volume with boost up to 200%, swipe to seek, double tap to skip (stacks), pinch to zoom, hold for 2x
- 5 aspect modes, auto-rotation by video, screen lock, picture-in-picture, background playback
- External subtitles with charset detection (CP1251 etc.), subtitle styling, track selection
- Equalizer, bass boost, virtualizer, sleep timer, speed 0.25x to 4x, frame screenshots
- Resume where you left off, folder playlist with auto-advance

**Library**
- Folders or all videos, list or grid, sorting, search, "Continue watching", music tab, mini player
- Import music and books from chosen folders and files (Storage Access Framework, works with `.nomedia` folders too)

**Audiobooks**
- A folder of books where each subfolder is a book; CD1 / CD2 parts are merged
- Per-book position and speed; chapters from files, from m4b/m4a (Nero `chpl` and QuickTime chapters) and from CUE sheets
- Bookmarks with notes, character notes, listening statistics
- Sleep timer: by time or to the end of the chapter, shake to extend, fade out, automatic night timer
- Smart rewind after a pause, jump history with undo, silence skipping, volume boost
- Custom covers per book; list or tile view
- Imports progress from Smart AudioBook Player (`position.sabp.dat`)

## Building

Requires the Android SDK (compileSdk 36) and JDK 17+.

```bash
./gradlew :app:assembleRelease
```

The APK ends up in `app/build/outputs/apk/release/`.

To sign with your own key, copy `keystore.properties.example` to `keystore.properties` and fill in the keystore path and passwords. Without that file the release build is signed with the debug key.

## Tech

Kotlin, Jetpack Compose (Material 3), AndroidX Media3 1.9 (ExoPlayer, MediaSession), [Jellyfin Media3 FFmpeg decoder](https://github.com/jellyfin/jellyfin-androidx-media), Coil 3.

## License

[GPL-3.0](LICENSE). The app bundles the Jellyfin FFmpeg decoder, which is GPL-3.0, so the app is released under the same license.

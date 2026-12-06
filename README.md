<div align="center">

# Glimpse

**Liquid-glass native Android file manager, Hi-Res music player, video player, and PDF suite.**

[![Latest Release](https://img.shields.io/github/v/release/DhruvilGovani/Glimpse?style=for-the-badge&color=38BDF8&label=Release)](https://github.com/DhruvilGovani/Glimpse/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-Native-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/DhruvilGovani/Glimpse/releases)

[Download Latest APK](https://github.com/DhruvilGovani/Glimpse/releases/latest) · [Report a Bug](https://github.com/DhruvilGovani/Glimpse/issues)

</div>

---

## Screenshots

<table>
  <tr>
    <td align="center"><img src="assets/screenshots/home-default.png" width="210" alt="Home Dashboard" /><br /><sub><b>Home · Aurora Glass</b></sub></td>
    <td align="center"><img src="assets/screenshots/home-custom-wallpaper.png" width="210" alt="Custom Wallpaper Glassmorphism" /><br /><sub><b>Home · Custom Wallpaper</b></sub></td>
    <td align="center"><img src="assets/screenshots/browse.png" width="210" alt="Browse Internal Storage" /><br /><sub><b>Browse · Storage Explorer</b></sub></td>
    <td align="center"><img src="assets/screenshots/pdf-viewer.png" width="210" alt="Native PDF Viewer" /><br /><sub><b>Native PDF Viewer</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="assets/screenshots/music-player.png" width="210" alt="Hi-Res Music Player" /><br /><sub><b>Hi-Res Music Player</b></sub></td>
    <td align="center"><img src="assets/screenshots/music-menu.png" width="210" alt="Music Player More Menu" /><br /><sub><b>Frosted Player Menu</b></sub></td>
    <td align="center"><img src="assets/screenshots/music-lyrics.png" width="210" alt="Word-Sync Lyrics" /><br /><sub><b>Word-Sync Lyrics</b></sub></td>
    <td align="center"><img src="assets/screenshots/video-player.png" width="210" alt="Native Video Player" /><br /><sub><b>Hardware Video Player</b></sub></td>
  </tr>
</table>

---

## Features

### Liquid-Glass Design & Customization
* **Real-Time GPU Glassmorphism:** Screen-aligned frosted blur across cards, floating navigation pill, circle buttons, and bottom sheets.
* **Wallpapers & Theme Engine:** Auto, Light, and Dark modes with 6 built-in mesh presets (*Aurora, Ocean, Sunset, Nebula, Forest, Minimal*) or any photo from your gallery, plus live sliders for blur radius, glass opacity, wallpaper dim, corner radius, and custom accent hue.
* **Custom App Fonts:** Switch live between **Plus Jakarta Sans**, **Outfit**, or import any **`.ttf`** font file (Music Player retains Poppins for lyrics clarity).
* **Custom Broken-Outline Icons:** Hand-crafted vector icon set with cohesive discontinuous strokes across the entire app.

### File Manager & Power Tools
* **Proportional Home Dashboard:** Storage usage card with interactive **Storage Analytics** donut chart, customizable **Quick Categories** (up to 8), Recent carousel, and Pinned folders bar.
* **Fast Storage Explorer:** Breadcrumb navigation, recursive folder sizes, List & Grid views (2 or 3 columns) with preserved scroll positions when opening and closing previews.
* **Complete File Operations:** Multi-select Copy, Move, safe Rename (collision-protected), Share, Create file/folder, live Search across files/folders/categories, and automatic `MediaStore` syncing.
* **Archives & Recycle Bin:** Built-in `.zip` inspector, compressor, and extractor, plus a Recycle Bin with configurable auto-cleanup (`7 d`, `14 d`, or `30 d`) and one-tap restore.
* **Wireless FTP Server:** Start an on-device FTP server over Wi-Fi with configurable port (`1024–65535`), username, and password.

### Hi-Res Music Player & Circular Mini-Player
* **Dynamic Album Color Mesh:** Extracts multi-quadrant hues from album art for a fluid backdrop, adaptive tilted pebble play/pause button, and live-tinted progress ring.
* **Hi-Res Metadata & Lyrics:** Displays codec, bit depth, and sample rate (`FLAC · 16-bit · 44.1 kHz`), supports embedded (`ID3`/`FLAC`/`OGG`/`MP4`) and sidecar `.lrc` lyrics with glowing **letter-by-letter Word Sync**, animated **3-dot instrumental break indicators**, and an offline **Lyrics Romanizer** for Hindi/Devanagari & Indic scripts.
* **Gestures & Circular Mini-Player:** Pull down anywhere on the player to minimize into a circular album-art disc docked beside the nav pill:
  * **Tap:** Play / Pause
  * **Swipe Left / Right:** Next / Previous track in queue
  * **Swipe Up:** Re-open full player
  * **Swipe Down:** Dismiss & stop playback
  * **Press & Hold:** Reveal song title badge
* **Playback Controls:** Blurred in-player More menu with Background Play, Sleep Timer, Speed & Pitch, Lyrics Sync Offset (`±0.1s`), Loop modes, Shuffle, and live Queue editing.

### Native Video Player
* **Hardware-Accelerated Playback:** Immersive edge-to-edge `SurfaceView` with `HW Dec` / codec / resolution badge and folder queue support.
* **Gestures & HUD:** Left-side swipe for brightness (auto-restored on exit), right-side swipe for volume, double-tap `±10s` seek, UI lock, orientation toggle, and Fit / Fill / Stretch aspect modes.
* **Compact Settings Menu:** Switch embedded audio tracks, select embedded or external `.srt`/`.vtt` subtitles, adjust playback speed (`0.5x–2.0x`), and cycle repeat modes.

### Native PDF Viewer
* **Zero-Lag Rendering:** Native `PdfRenderer` engine with `LruCache` page caching, neighbor prefetching, pinch-to-zoom (`1x–4x`), pan, and double-tap zoom.
* **Minimal Glass Overlays:** Unblurred top bar (Back, PDF title, Settings gear) and bottom page indicator.
* **Compact Settings Menu:**
  * **View as:** 1-tap toggle between **Continuous** scroll and **Single** page mode.
  * **Markup:** Pen, Highlighter, fading Laser Pointer, Eraser, color swatches, `S`/`M`/`L` stroke widths, Undo/Redo, and export to `_marked.pdf`.
  * **Compress PDF:** Light (`130 DPI`), Balanced (`105 DPI`), or Maximum (`80 DPI`) compression exported to `_compressed.pdf`.
  * **Print:** Opens Android's native system print dialog (including active markups).

### In-App GitHub Updater
* Automatically checks `DhruvilGovani/Glimpse` releases as soon as internet is available, prompts on Home (with a **Never prompt on Home** toggle in Settings), and downloads & installs the latest signed APK directly inside the app.

---

## Tech Stack & Build

| Component | Details |
| :--- | :--- |
| **Language & UI** | Kotlin · Jetpack Compose · Material 3 |
| **Media & Docs** | Android `MediaPlayer`, `MediaExtractor`, `PdfRenderer`, `PdfDocument`, `PrintManager` |
| **Networking** | Apache Mina FTPServer · GitHub Releases REST API |
| **Build System** | Gradle 8.7 · JDK 17 · Automated GitHub Actions signed release workflow |

```bash
git clone https://github.com/DhruvilGovani/Glimpse.git
cd Glimpse/android
gradle assembleRelease
```

---

## Developer

Built and maintained by **Dhruvil Govani**.

* **GitHub:** [DhruvilGovani](https://github.com/DhruvilGovani)
* **Telegram:** [@DhruvilGovani](https://t.me/DhruvilGovani)
* **Instagram:** [@pvtt_dhruvil](https://instagram.com/pvtt_dhruvil)

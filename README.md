<div align="center">

# Glimpse

**Liquid-glass native Android file manager, Hi-Res music player, video player, archive utility, and document suite.**

[![Latest Release](https://img.shields.io/github/v/release/DhruvilGovani/Glimpse?style=for-the-badge&color=38BDF8&label=Release)](https://github.com/DhruvilGovani/Glimpse/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-Native-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/DhruvilGovani/Glimpse/releases)

[Download Latest APK](https://github.com/DhruvilGovani/Glimpse/releases/latest) · [Report a Bug](https://github.com/DhruvilGovani/Glimpse/issues)

</div>

---

## Screenshots

<div align="center">
<table>
  <tr>
    <td align="center"><img src="assets/screenshots/home-default.png" width="205" alt="Home Dashboard" /><br /><sub><b>Home · Cover-Flow & Liquid Glass</b></sub></td>
    <td align="center"><img src="assets/screenshots/browse.png" width="205" alt="Browse Internal Storage" /><br /><sub><b>Browse · Storage Explorer</b></sub></td>
    <td align="center"><img src="assets/screenshots/pdf-viewer.png" width="205" alt="Native PDF Viewer" /><br /><sub><b>Native PDF Suite</b></sub></td>
    <td align="center"><img src="assets/screenshots/text-viewer.png" width="205" alt="Text & Code Viewer" /><br /><sub><b>Text & Code Viewer</b></sub></td>
  </tr>
</table>
<table>
  <tr>
    <td align="center"><img src="assets/screenshots/music-player.png" width="215" alt="Hi-Res Music Player" /><br /><sub><b>Hi-Res Music Player</b></sub></td>
    <td align="center"><img src="assets/screenshots/music-lyrics.png" width="215" alt="Synced Word Lyrics" /><br /><sub><b>Word-Sync Lyrics</b></sub></td>
    <td align="center"><img src="assets/screenshots/video-player.png" width="215" alt="Hardware Video Player" /><br /><sub><b>Hardware Video Player</b></sub></td>
  </tr>
</table>
</div>

---

## Highlights

### True Liquid-Glass Engine & Customization
* **Real-Time AGSL Glassmorphism:** `RenderNode` + `RenderEffect` backdrop pipeline with SDF rounded-rect optical lens refraction, 7-band chromatic dispersion, vibrancy color matrices, and dual-lobe specular rims on Android 13+ (graceful blur & gradient fallbacks down to Android 8.0).
* **Glass Presets & Fine Controls:** One-tap presets (**Clear Glass**, **Soft Glass**, **Frost Blur**) plus live sliders for blur radius, opacity, refraction strength, corner radius, and wallpaper dim.
* **Wallpapers, Fonts & Languages:** Auto / Light / Dark modes, 6 built-in mesh wallpapers or custom gallery images, **Outfit** (default), **Plus Jakarta Sans**, **Urbanist**, or custom `.ttf` fonts, and 6 languages (**English, Hindi, Spanish, French, German, Portuguese**).
* **Custom Broken-Outline Icons & Spring Physics:** Cohesive discontinuous vector icon set paired with bouncy spring-driven press and transition animations.

### File Manager, Storage Analytics & Power Tools
* **Redesigned Home Dashboard:** Live Storage summary card with interactive **Storage Analytics** breakdown (including optional Restricted Settings `StorageStatsManager` access to separate app cache from true system files), customizable **Quick Categories**, **Cover-Flow** (or **Side-by-side**) Recent carousel with a quick `Recents >` card, and Pinned Folders.
* **Fast Storage Explorer:** Breadcrumb path bar, 3-column Image grid view, 2/3-column Grid & List modes, recursive folder sizes & item counts, instant search, Recycle Bin with auto-cleanup (`7 d / 14 d / 30 d`), and **Shizuku / Root** integration for protected Android paths.
* **7-Zip Multi-Format Archives:** Inspect, extract, and compress **`.zip`, `.7z`, `.rar`, `.tar`**, and more via **7-Zip-JBinding**, with an optional **Background Miniplayer** disc showing live extraction/compression progress.
* **HTTPS Web Share, FTP Server & Private Wallet:** Built-in Wi-Fi **HTTPS/HTTP Web Share** with PIN auth and Apache Mina **FTP Server**, plus a PIN-locked **Private Wallet** vault.

### Hi-Res Music Player & Audio Tag Editor
* **Rich Dynamic Backdrop:** Multi-quadrant smoky color mesh extracted from cover art, adaptive tilted pebble play/pause button, and live progress ring.
* **Lyrics & Metadata Editor:** Embedded & `.lrc` **Word-Sync Lyrics**, animated instrumental break dots, offline **Lyrics Romanizer**, double-tap 5s cover-edge skip, and an in-app **Metadata & Cover Art Editor** (tags, artwork, and embedded lyrics).
* **Circular Miniplayer Multitasking:** Minimize to a floating draggable disc (`Tap`: Play/Pause, `Left/Right`: Track switch, `Up`: Reopen, `Down`: Stop).

### Hardware Video Player & Media Suite
* **Ambient Mode & Live Seek Previews:** YouTube-style **Ambient Mode** (in Fit mode) and scrubbed storyboard/keyframe **Seek Preview Thumbnails** directly over the seekbar.
* **Play as Audio & Continuity:** Hand off any video into the audio miniplayer (`Play as audio >`) and resume back cleanly into the video player, with resume-where-left prompts, **Hold for 2× Speed**, configurable skip intervals (`2s / 5s / 10s / 20s`), and optional brightness/volume gestures.
* **Native Photos & Document Suite:** Swipeable full-screen Photos viewer, plus native **PDF, DOCX/ODT, PPT/PPTX, and Text/Code** viewers that automatically **reopen from where you left off** with Continuous/Single-page modes, Pen/Highlighter/Laser markup, search, print, and PDF compression/export.

### In-App GitHub Updater
* Checks `DhruvilGovani/Glimpse` GitHub Releases on demand or at startup and installs signed release APKs directly in-app.

---

## Tech Stack & Build

| Component | Details |
| :--- | :--- |
| **Language & UI** | Kotlin · Jetpack Compose · Material 3 · AGSL `RuntimeShader` |
| **Archives & Servers** | `7-Zip-JBinding-4Android` · Apache Mina FTPServer · Embedded HTTPS/HTTP Server |
| **Media & Documents** | `MediaPlayer` · `MediaExtractor` · `PdfRenderer` · `PdfDocument` · Native DOCX/PPTX/Text Engines |
| **Build System** | Gradle · JDK 17 · GitHub Actions Signed Release Workflow |

```bash
git clone https://github.com/DhruvilGovani/Glimpse.git
cd Glimpse/android
./gradlew assembleRelease
```

---

## Credits & Acknowledgements

* **Inspired by:** [Senzme/Nfile](https://github.com/Senzme/Nfile) and **Artefact**
* **Liquid Glass Shaders:** AGSL SDF refraction, chromatic dispersion, and specular rim formulations adapted from [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) (Apache License 2.0)
* **Open-Source Libraries:** `7-Zip-JBinding-4Android`, Apache Mina FTPServer

---

## Developer

Built and maintained by **Dhruvil Govani**.

* **GitHub:** [DhruvilGovani](https://github.com/DhruvilGovani)
* **Telegram:** [@DhruvilGovani](https://t.me/DhruvilGovani)
* **Instagram:** [@pvtt_dhruvil](https://instagram.com/pvtt_dhruvil)

---

<div align="center">

<sub>Made with ❤️</sub>

</div>

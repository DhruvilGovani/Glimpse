<div align="center">

<!-- Vector App Icon -->
<svg width="116" height="116" viewBox="0 0 108 108" fill="none" xmlns="http://www.w3.org/2000/svg">
  <defs>
    <linearGradient id="bgGrad" x1="0" y1="0" x2="108" y2="108" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#0E1F4A"/>
      <stop offset="50%" stop-color="#251A5E"/>
      <stop offset="100%" stop-color="#07404A"/>
    </linearGradient>
    <linearGradient id="folderGrad" x1="30" y1="32" x2="78" y2="76" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#38BDF8" stop-opacity="0.72"/>
      <stop offset="100%" stop-color="#818CF8" stop-opacity="0.52"/>
    </linearGradient>
    <linearGradient id="glassShine" x1="30" y1="46" x2="78" y2="76" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.34"/>
      <stop offset="100%" stop-color="#FFFFFF" stop-opacity="0.12"/>
    </linearGradient>
  </defs>
  <rect x="2" y="2" width="104" height="104" rx="28" fill="url(#bgGrad)" stroke="#FFFFFF" stroke-opacity="0.35" stroke-width="2"/>
  <path d="M30 38C30 34.6863 32.6863 32 36 32H48L53 37H72C75.3137 37 78 39.6863 78 43V70C78 73.3137 75.3137 76 72 76H36C32.6863 76 30 73.3137 30 70V38Z" fill="url(#folderGrad)" stroke="#FFFFFF" stroke-opacity="0.8" stroke-width="2.2"/>
  <path d="M30 50C30 47.7909 31.7909 46 34 46H74C76.2091 46 78 47.7909 78 50V70C78 73.3137 75.3137 76 72 76H36C32.6863 76 30 73.3137 30 70V50Z" fill="url(#glassShine)"/>
</svg>

# Glimpse

**A modern Glassmorphism file manager & built-in media suite for Android.**

[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/DhruvilGovani/Glimpse)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Latest Release](https://img.shields.io/github/v/release/DhruvilGovani/Glimpse?style=for-the-badge&color=38BDF8&label=Release)](https://github.com/DhruvilGovani/Glimpse/releases)

[Download Latest APK](https://github.com/DhruvilGovani/Glimpse/releases) · [Report a Bug](https://github.com/DhruvilGovani/Glimpse/issues) · [Request a Feature](https://github.com/DhruvilGovani/Glimpse/issues)

</div>

---

## ✨ Overview

**Glimpse** reimagines Android file management with a real-time **Glassmorphism** interface—frosted translucent cards, customizable wallpaper blur and opacity, custom photo backgrounds, and spring-driven animations—paired with native, zero-bloat **Music**, **Video**, and **Image** players so you never have to bounce between external apps.

---

## 📸 Screenshots

<div align="center">

| Home & Storage Overview | Glassmorphism File Browser | Adaptive Music Player |
| :---: | :---: | :---: |
| <img src="assets/home.png" alt="Home Screen" width="260"/> | <img src="assets/browse.png" alt="Browse Screen" width="260"/> | <img src="assets/player_cover.png" alt="Music Player Cover" width="260"/> |

| Letter-by-Letter Glow Sync | Native Video Player |
| :---: | :---: |
| <img src="assets/lyrics_glow.png" alt="Letter-by-Letter Glow" width="260"/> | <img src="assets/video_player.png" alt="Video Player" width="260"/> |

</div>

> **Tip:** Save your 5 screenshots in an `assets/` folder in the repository root with the filenames above (`home.png`, `browse.png`, `player_cover.png`, `lyrics_glow.png`, `video_player.png`)—or replace the `src` paths with your uploaded image URLs.

---

## 🚀 Key Features

### 🧊 Glassmorphism UI & Customization
* **Real-Time Frosted Glass:** Dynamic backdrop blur, customizable glass opacity, corner radius styles (*Crisp*, *Soft*, *Pill*), and custom accent hues.
* **Wallpapers & Custom Photos:** Built-in curated gradients (*Aurora*, *Ocean*, *Sunset*, *Nebula*, *Forest*, *Minimal*) or pick any photo from your gallery with adjustable dim control.
* **Organized Settings:** Clean, categorized settings sub-menus (*Appearance & Glassmorphism*, *Layout & Navigation*, *Storage & Behavior*, *Power Tools & FTP*, *Advanced & Maintenance*, and *App & Developer*).

### 📂 Fast File Management & Power Tools
* **Smart Home Dashboard:** Live internal storage breakdown with interactive donut chart analytics, category shortcuts (*Images*, *Videos*, *APKs*, *Archives*, *Downloads*, *Documents*, *Audio*), recent files carousel, and customizable pinned folders.
* **Full File Operations:** Multi-select copy, move, rename, share, batch `.zip` compression, archive inspection & extraction, and recursive folder size calculation.
* **Recycle Bin:** Safe soft-delete with configurable auto-purge retention (`7`, `14`, or `30` days), one-tap restore, or permanent wipe.
* **Wireless FTP Server:** Built-in local Wi-Fi FTP server with configurable port and credentials for seamless PC transfers.

### 🎵 Adaptive Hi-Res Music Player
* **Album-Art Color Extraction:** Full-bleed cover art dissolves smoothly into a dominant color palette extracted directly from the track's artwork, complete with an organic pebble Play/Pause control.
* **Hi-Res Codec Telemetry:** Live audio format, bit-depth, and sample rate readout (`FLAC · 24-bit · 96 kHz`, `WAV · 16-bit · 48 kHz`, `MP3`, `ALAC`, `OGG`, `OPUS`).
* **Letter-by-Letter Glow Lyrics:** Automatically extracts embedded lyrics (`ID3v2 USLT/SYLT`, `FLAC/OGG Vorbis`, `MP4 ©lyr`) and sidecar `.lrc` files—rendering smooth letter-by-letter illumination in a clean geometric typeface with adjustable font scaling (`75%–150%`) and `±0.1s` sync offset.
* **Queue & Playback Controls:** Auto-queued folder playback, optional Background Play toggle with floating mini-player bar, Sleep Timer (minutes or end of track), and independent Speed & Pitch sliders.

### 🎬 Native Hardware-Accelerated Video Player
* **Clean HUD & Gestures:** Displays `HW Dec` badge with live codec and resolution summary (`AVC / AAC · 1080p`), single-tap HUD toggle, double-tap `±10s` seek, and left/right vertical swipe gestures for brightness and media volume.
* **Right-Side Settings Pop-Up:** Compact settings menu with quick chips for **Audio** track switching, **Subtitles** (embedded + `.srt`/`.vtt` loader), **Repeat** mode, and **Playback Speed**, alongside **Lock UI**, **Screen Orientation**, and **Fit / Fill / Stretch** aspect controls.

### 🖼️ Built-In Image Previewer
* Full-resolution EXIF-aware image viewer with pinch-to-zoom (`1x–5x`), pan, double-tap zoom, and minimal glass overlays.

---

## 🛠️ Tech Stack

* **Language:** Kotlin
* **UI Toolkit:** Jetpack Compose & Material 3
* **Media Engines:** Android native `MediaPlayer`, `MediaExtractor`, `MediaMetadataRetriever`, and `SurfaceView`
* **Wireless Transfer:** Apache MINA `FtpServer`
* **CI/CD:** Automated signed release APK builds via GitHub Actions

---

## 📥 Installation

1. Open the [**Releases**](https://github.com/DhruvilGovani/Glimpse/releases) page.
2. Download the latest **`Glimpse.apk`**.
3. Install the APK on your Android device (Android 8.0+) and grant **All files access** when prompted so Glimpse can manage your internal storage.

---

## 👨‍💻 Developer

Built and maintained by **Dhruvil Govani**.

* **GitHub:** [@DhruvilGovani](https://github.com/DhruvilGovani)
* **Telegram:** [@DhruvilGovani](https://t.me/DhruvilGovani)
* **Instagram:** [@pvtt_dhruvil](https://instagram.com/pvtt_dhruvil)
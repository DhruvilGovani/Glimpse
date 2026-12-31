# AGENTS.md — Glimpse

Guide for AI coding assistants working on **Glimpse** (`com.glimpse.files`), an open-source offline-first Android file manager, media player, document viewer, and utility suite built with Kotlin and Jetpack Compose.

---

## 1. How the User Works & Preferences

- **GitHub Push Workflow:**
  - Push changes directly to `main` on `DhruvilGovani/Glimpse` — no `zip2git` bundle needed.
  - GitHub Actions (`.github/workflows/build-apk.yml`) builds a 3-day `Glimpse-test-build` APK artifact on normal pushes to `main`. Only push `v*` tags when cutting an official GitHub Release.
  - Note: The user is in weekly maintenance mode (bug hunts & small features). Keep commits clean and focused, and avoid mixing files from other repos.
- **Communication Style:**
  - Keep responses concise, direct, and scannable. No bloated essays or filler.
  - For changelogs, keep every bullet short (2–3 lines max) so it can be pasted directly into GitHub Releases.
  - When a task has meaningful design tradeoffs (or when `/grill-me` is requested), inspect the codebase first and ask **one question at a time** with a recommended option first.
  - If a session pauses due to network issues, resume seamlessly from where work left off when the user says to continue.
- **Strict Coding & Privacy Rules:**
  - **No tracking, analytics, or automatic geolocation.** Keep `INTERNET` strictly for explicit user-relevant features (GitHub update checks, download counts, local FTP/HTTPS Web Share).
  - **Do not rename existing asset/screenshot filenames** in `assets/` or `README.md` (replace in place instead so links don't break).
  - **Avoid unnecessary new Gradle dependencies** — prefer pure Kotlin and built-in Android SDK / Compose APIs so CI builds remain fast and reliable.
  - **Full 6-language localization:** Every user-visible string MUST be added to `AppStrings.kt` across all 6 maps (`EnglishMap`, `HindiMap`, `SpanishMap`, `FrenchMap`, `GermanMap`, `PortugueseMap`) with **zero** missing keys.
  - **Respect UI references faithfully:** When the user attaches screenshots or references an open-source repo, replicate the structure/mechanics accurately while adapting visuals to Glimpse's Liquid Glass theme (unless told otherwise, e.g., no touch bounce in Photo Editor).
  - **Verify imports & syntax strictly** before handing off a zip — especially explicit imports in `MainActivity.kt`, `GlimpseViewModel.kt`, and `FileRepository.kt`, plus `str.*`, `BrokenIcons.*`, and `Icons.Rounded.*` references.

---

## 2. Project & Build Stack

- **Package / Namespace:** `com.glimpse.files`
- **Versioning:** `versionCode = (GITHUB_RUN_NUMBER ?: 1) + 10`, `versionName = "2.0.$buildNum"`
- **Signing:** Release & debug builds share `android/app/glimpse-release.jks` so APKs are updatable in place without uninstalling.
- **SDK & Toolchain:**
  - AGP `8.5.2`, Kotlin `1.9.24`
  - `compileSdk = 34`, `minSdk = 26`, `targetSdk = 34`, Java/Kotlin target `17`
  - `compose-bom:2024.06.00`, `kotlinCompilerExtensionVersion = "1.5.14"`
- **Key Dependencies (`android/app/build.gradle.kts`):**
  - Jetpack Compose (`ui`, `ui-graphics`, `foundation`, `material3`, `material-icons-extended`)
  - `androidx.core:core-ktx:1.13.1`, `androidx.activity:activity-compose:1.9.1`, `lifecycle-*-2.8.4`, `kotlinx-coroutines-android:1.8.1`
  - `org.apache.ftpserver:ftpserver-core:1.2.0`, `org.slf4j:slf4j-nop:1.7.36`
  - `com.github.omicronapps:7-Zip-JBinding-4Android:Release-16.02-2.03`
  - **No `androidx.exifinterface` or Rust/UniFFI.** Use `android.media.ExifInterface`.
- **Fonts (downloaded by `.github/workflows/build-apk.yml` into `res/font/`):**
  - `poppins_*.ttf`, `plus_jakarta_sans_*.ttf`, `outfit_*.ttf` (**default app font**), `mojangles_regular.ttf` (plus user-imported `.ttf`/`.otf`).
- **Permissions (`AndroidManifest.xml`):**
  - `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` (maxSdk 32), `MANAGE_EXTERNAL_STORAGE`
  - `PACKAGE_USAGE_STATS`, `QUERY_ALL_PACKAGES`
  - `INTERNET`, `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`
  - `REQUEST_INSTALL_PACKAGES`, `REQUEST_DELETE_PACKAGES`
- **Adaptive Launcher Icons (5 `<activity-alias>` entries):**
  - `.MainActivityDefault`, `.MainActivityFrosted`, `.MainActivitySunset`, `.MainActivityEmerald`, `.MainActivityMono`
- **FileProvider paths (`res/xml/file_paths.xml`):**
  - `<external-path name="external_files" path="." />`
  - `<cache-path name="shared_apks" path="shared_apks/" />`
  - `<root-path name="root" path="." />`

> **Note on Compose BOM `2024.06.00`:** Do not use newer Compose APIs absent from BOM `2024.06.00` (e.g., use `onSizeChanged` rather than newer layout-size hooks), and avoid `LongArray` compound assignment (`+=`) with shifted/masked `Int` expressions (explicitly write `arr[i] = arr[i] + value.toLong()`).

---

## 3. Repository & Architecture Map

```text
.github/workflows/build-apk.yml   # Downloads fonts, builds & signs APK
README.md                         # Credits Senzme/Nfile & Artefact; ends with "Made with ❤️"
assets/                           # Screenshots (keep filenames intact!)
android/app/src/main/java/com/glimpse/files/
├── MainActivity.kt               # Edge-to-edge host, nav pill, miniplayer discs, overlay router
├── data/
│   ├── AppStrings.kt             # 6-language string registry (908 keys per map, 5448 total put() calls)
│   ├── AppUpdateManager.kt       # GitHub Release check, download progress & APK install
│   ├── ArchiveEngine.kt          # 7z/RAR/ZIP extraction & compression (7-Zip-JBinding)
│   ├── AudioTagEditor.kt         # Embedded metadata, cover art & lyrics editing
│   ├── DocxEngine.kt             # DOCX parser/renderer
│   ├── DocxThumbRenderer.kt      # DOCX thumbnail generator
│   ├── FileRepository.kt         # FS ops, Shizuku fallback, caches (<=30MB), codec parsing,
│   │                             #   StorageStatsManager, App Manager loader, Photo save/overwrite
│   ├── LyricsRomanizer.kt        # Lyrics transliteration/romanization
│   ├── Models.kt                 # AppSettings, FileItem, InstalledAppItem, AppManagerSort, etc.
│   ├── PdfExporter.kt            # PDF export utilities
│   ├── PptxEngine.kt             # PPTX parser/renderer
│   ├── ShizukuFileService.kt     # Privileged Binder file service
│   ├── ShizukuRootManager.kt     # Shizuku lifecycle & file transfer helper
│   └── WebShareServer.kt         # Local HTTPS Web Share server
└── ui/
    ├── AppManager.kt             # Dedicated App Manager (User Installed | System Packages)
    ├── BrokenIcons.kt            # Custom vector icons
    ├── DocxViewer.kt             # DOCX viewer with resume memory
    ├── GlimpseViewModel.kt       # Central state, OverlayScreen sealed interface, audio/archive/update jobs
    ├── HomeAndBrowse.kt          # Home (Recents carousel, Quick Categories, Storage card, Pinned) & Browse
    ├── LiquidGlass.kt            # AGSL refraction, chromatic aberration, 3D bevel/rim, backdrops
    ├── MusicPlayer.kt            # Now Playing, Lyrics, Queue, MiniMusic/Archive/Update discs
    ├── Overlays.kt               # Category lists, Search, Storage Analytics, Settings, ImagePreview, etc.
    ├── PdfViewer.kt              # PDF viewer with resume memory
    ├── PhotoEditor.kt            # 5-mode photo editor UI (NO liquid glass touch bounce)
    ├── PhotoEditorEngine.kt      # Pure-Kotlin 12-param develop pipeline, crop/marks/fonts engine
    ├── PptViewer.kt              # PPTX viewer with resume memory
    ├── PrismBackdrop.kt          # Yigder/Prism 6x6 flipped/scrambled smoothstep blur mesh backdrop
    ├── PrivateWallet.kt          # Password-protected private vault
    ├── SheetsAndDialogs.kt       # Action sheets, Archive progress, HomeUpdatePromptSheet + Markdown parser
    ├── TextViewer.kt             # Text viewer with resume memory
    ├── ThemeAndComponents.kt     # GlimpsePalette, fonts, GlassCard, GlassCircleButton, formatBytes
    └── VideoPlayer.kt            # Video player, ambient mode, seek preview, spontaneous HUD
```

**`OverlayScreen` routes (`GlimpseViewModel.kt`):**
`CategoryList`, `Search`, `StorageAnalytics`, `AppManager`, `MoreTools`, `RecycleBin`, `FtpServer`, `WebShare`, `Settings`, `ZipInspector`, `ImagePreview`, `PhotoEditor`, `MusicPlayer`, `VideoPlayer`, `PdfViewer`, `PptViewer`, `DocxViewer`, `TextViewer`, `PrivateWallet`.

---

## 4. Key Architecture & Design Decisions

- **Liquid Glass (`LiquidGlass.kt`):**
  - Real AGSL lens refraction + chromatic aberration + specular rim (with pre-API-33 gradient fallbacks).
  - Optimized for smoothness with scene backdrop caching (up to ~30 MB budget).
  - User toggles in **Settings → Appearance**:
    - `chromaticAberrationEnabled` (`"chromatic_aberration"`, default `true`) — passes `0f` to AGSL shaders when disabled so the shader fast path skips RGB dispersion.
    - `glass3dEffect` (`"glass_3d_effect"`, default `true`) — boosts dome bevel/refraction/`depthEffect` and adds vertical inner bevel occlusion + crisp top catchlight in both `drawSpecularRim(...)` and `LiquidRimNode.draw()`.
- **Defaults & Typography:**
  - `ThemeMode.Dark` is the default theme.
  - `Outfit` is the default font; `Poppins` weight/letter-spacing is tuned for the music player.
  - Appearance section is titled **`Appearance`** (not "Appearance & Glassmorphism").
- **Bottom Navigation & Circular Miniplayer Discs (`MainActivity.kt`):**
  - `MiniMusicPlayerDisc`: Music & background video-as-audio playback (swiping/opening restores the originating player — video returns to video player).
  - `MiniArchiveProgressDisc`: Background archive extract/compress (swipe up/tap opens progress; no swipe down or left/right).
  - `MiniUpdateDisc`: Replaces the intrusive auto-popup updater on Home tab only. **Tap or swipe up** opens `HomeUpdatePromptSheet`; **swipe down** ignores for the current session; no left/right actions. Automatically hides while the music or archive miniplayer is active.
- **Photo Editor Exception:**
  - **No liquid glass touch bounce effects** inside `PhotoEditor.kt` — flat frosted dark glass bars (`#090A0F` canvas, Glimpse theme accent, plain `clickable` interactions).
- **Music Player Backdrop (`PrismBackdrop.kt`):**
  - Ported from `Yigder/Prism` (`Backdrop.kt`): 6×6 flipped/scrambled smoothstep color mesh + WCAG `<= 0.18` luminance cap + baked `32.dp` Gaussian blur + `900ms` crossfade + subtle drift (`PrismFullArtworkBlurBackdrop` for Lyrics/Queue).
- **Audio Codec Detection (`FileRepository.kt`):**
  - Inspects container headers first (FLAC `STREAMINFO` skipping ID3v2, RIFF/WAV `fmt `, MP4/M4A `alac` atom, AIFF `COMM`) before trusting `MediaExtractor.KEY_PCM_ENCODING`; never aliases `WAV` as `FLAC`; cache key prefixed with `"v2|..."`.
- **Settings Categories (`Overlays.kt`):**
  - Split into clean categories: `Appearance`, `Layout & Navigation`, `Storage`, `Behavior`, `Audio and Video Player`, `Power Tools`, and `App & Developer`. **All audio and video settings MUST be placed under `Audio and Video Player`** (including lyrics font size, romanize lyrics, crossfade, double-tap cover skip, show audio codec, all video player toggles/skip interval, and the dedicated `Subtitles` style sub-page). `Keep screen on` stays in `Behavior` since it also covers Photo Editor and document viewers; `Hide system nav bar` and `Hide status bar` stay under `Layout & Navigation`.
- **Privacy & Cache:**
  - Automatic geolocation is permanently removed.
  - Disk/memory thumbnail cache budget capped around ~30 MB.

---

## 5. Summary of Features Built & Fixed

- **Liquid Glass & Motion:** True AGSL refraction/dispersion, performance pass, 30 MB cache tuning, punchier spring transitions, `chromaticAberrationEnabled` and `glass3dEffect` toggles, 5 themed adaptive app icons.
- **Home & Navigation:** Recent Cover-Flow + gentle arc carousel (with `Recents >` card & layout toggle to revert side-by-side), fixed empty-space behavior when Recents/Pinned are hidden, instant `StatFs` storage card with refresh spin/shimmer, real Home refresh button (replacing search on Home), image quick category 3-column borderless thumbnail grid, zip icon in address bar, fixed customize shortcuts UI.
- **Music Player:** Fixed More-menu crash, shifted compact header layout, metadata & cover editor (including embedded lyrics), closer/larger instrumental break dots, removed `.bg` tag in lyrics, double-tap cover edges 5s skip (with toggle), equal-power dual-`MediaPlayer` crossfade (`3.0s` auto / `1.5s` manual, toggle in Behavior), `Yigder/Prism` backdrop, container-accurate codec/bit-depth detection, centered `"from <album>"` label above the drag handle (Cover page only, hidden if missing), morph-to-miniplayer pull-down animation (drag rounds/shrinks card, release past threshold or flick down morphs into bottom-right disc).
- **Video Player:** `"Play as audio >"` chip returning to video on restore, brightness/volume toggle (off by default), hold-to-2x speed (on by default), codec show/hide toggle, skip interval (2/5/10/20s), resume playback prompt, swapped button positions, YouTube-style Ambient mode (Fit mode only, on by default), live scrubbing seek preview thumbnails, spontaneous zero-wait pause/HUD reveal.
- **Image Viewer & Photo Editor:** Swipe left/right at 1× zoom in `ImagePreviewOverlayScreen`, Edit button in viewer top bar + `"Edit image"` in file More menu, full pure-Kotlin replication of **ArtefactApp/Artefact**'s 5-mode editor (**Adjust**, **Crop**, **Blur**, **Draw**, **Text**) with all 12 LightCraft adjustments, rule-of-thirds crop + ±45° straighten dial, Blur/Pixelate/Erase brush, 10-color Draw pen, Text with Glimpse fonts + `.ttf`/`.otf` import + 3 styles + pinch/rotate/snap, Google Photos-style split **Save / ▾ Save as copy** button, format-preserving export (`JPEG 92%`, `PNG`, `WebP 92%`), automatic thumbnail & viewer cache refresh (`imageEditRevision`).
- **Storage Analytics & App Manager:** Redesigned pie chart screen, `"Allow restricted settings..."` chip (hides once granted) calculating app cache & true OS System size, tapping **Apps** opens a dedicated **App Manager** (`User Installed` | `System Packages`, opaque `LiquidWallpaper` backdrop, search, sort by Size/Alphabetical/Newest, Usage Access chip, lazy-cached icons, bottom action sheet with Launch / **App Info** / Uninstall hidden on pure system packages; Share APK removed). Item count pill moved from `ImagePreviewOverlayScreen` to the top-right header of every quick category menu (`CategoryOverlayScreen`).
- **Archives, Power Tools & Docs:** 7-Zip-level `7z`/`RAR`/`ZIP` extraction & compression (`7-Zip-JBinding`), background archive miniplayer disc, HTTPS Web Share menu, redesigned Private Wallet password registration, document resume memory (`doc_resume_map` LRU 120) across PDF/DOCX/PPT/Text viewers.
- **Updater & Localization:** Non-intrusive Home-only `MiniUpdateDisc` (tap/swipe up opens sheet, swipe down ignores for session), expandable release notes (`Show more` / `Show less` when > 4 lines), full Markdown changelog renderer (`parseChangelogMarkdown`: headings, bullets, `***bold italic***`, `**bold**`, `*italic*`, `` `code` ``) used in both the popup and **Settings → App & Developer**, 6-language support (`English`, `Hindi`, `Spanish`, `French`, `German`, `Portuguese`) at `908/908` keys.

---

## 6. Known Pre-Existing Quirks

- `ui/Overlays.kt` has a harmless pre-existing duplicate import (`import androidx.compose.animation.core.spring`).
- Always verify delimiter balance on `data/FileRepository.kt` with a proper comment/string-aware pass (naive regex scripts can false-positive on `(` inside comments/strings).
- `ui/AppManager.kt` requires `REQUEST_DELETE_PACKAGES` (present in `AndroidManifest.xml`) and `cache-path` `shared_apks` (present in `res/xml/file_paths.xml`).
- `GlimpseViewModel.kt` uses explicit imports (not wildcard imports) — remember to add imports when referencing new types (e.g., `mutableIntStateOf`, `Intent`, `InstalledAppItem`).

---

## 7. Verification Checklist Before Pushing

Before committing and pushing to `main`:

1. **AppStrings parity:** Confirm all 6 maps (`English`, `Hindi`, `Spanish`, `French`, `German`, `Portuguese`) have identical key counts and `missing_total=0`.
2. **Symbol checks:** Confirm zero unresolved `str.*` refs, zero unresolved `BrokenIcons.*` refs (against `ui/BrokenIcons.kt`), and all `Icons.Rounded.*` are explicitly imported in edited files.
3. **Syntax balance:** Verify `{}`, `()`, and `[]` balance on every created/modified `.kt` file.
4. **Duplicate imports:** Confirm no newly introduced duplicate imports.
5. **Clean commit & push:** Confirm `git status` has no stray scratch files, commit cleanly, and push to `main` (GitHub Actions builds the test APK automatically).

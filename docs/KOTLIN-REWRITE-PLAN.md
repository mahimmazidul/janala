# Janala Kotlin Native Rewrite — Plan

> **Goal:** Replace the Capacitor/WebView/React Android shell with a native Kotlin + Jetpack Compose app
> that is smooth on **Android 15+**, lightweight in RAM, uses bounded concurrency for heavy catalog work,
> and keeps the same user-facing functionality. Heavy compilation, signing and release work runs in
> **GitHub Actions**. Same `applicationId` (`net.janala.app`) and same signing keystore secrets, so the
> new APK installs **as an update** over the existing released Janala APK.

## 0. What exists today (why it is heavy)

| Layer | Today | Cost |
|---|---|---|
| UI | React + TypeScript in a WebView (Capacitor) | WebView + JS engine + DOM + React tree + image bridges |
| Android shell | 30 Java files (~200 KB source), `JanalaVlcActivity` 72 KB, `JanalaPlayerActivity` 41 KB | Two parallel player stacks, JS↔native bridges |
| Native libs | `libvlc-all:3.6:0` (~30 MB), ExoPlayer 1.4.1, ZXing | High RAM, 4 KB ELF alignment risk on 16 KB-page Android 15 devices |
| Target | `compileSdk 34`, `targetSdk 34`, `minSdk 22` | Not Android 15 / 16 KB-page aware |
| Build | `build.yml`: npm → Capacitor → Gradle → signed APK | Node + npx in CI |

## 1. Target architecture (`kotlin/` — native Android only)

```
kotlin/
├── settings.gradle.kts, build.gradle.kts, gradle.properties
├── gradle/wrapper/                (Gradle 8.9)
└── app/
    ├── build.gradle.kts           (AGP 8.7.3, Kotlin 2.0.21, compile/targetSdk 35, minSdk 26)
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml    (net.janala.app, leanback + launcher, deep links, queries)
        ├── res/                   (existing launcher icons, banner, splash, strings copied from android/)
        └── java/net/janala/app/
            ├── JanalaApp.kt               Application: crash log, image cache budget, strict concurrency
            ├── data/
            │   ├── Models.kt              ServerEntry, RawItem, Title, MediaFile, Channel, Episode, Settings
            │   ├── SafeStore.kt           DataStore/SharedPreferences + chunked JSON (avoids 1 MB state bug)
            │   ├── SafeHttp.kt            OkHttp: deadlineMs, maxBytes, forbidden-host policy, stripSecrets
            │   ├── Connectors.kt          detectServer + 10 connectors (h5ai, autoindex, emby, jellyfin,
            │   │                          livetv, m3u, cms, flixhub, softin, portal)
            │   ├── DirectoryClient.kt     community directory, catalog, known-servers, version.json
            │   ├── CatalogRepository.kt   concurrent probe/scan, streaming parse, dedup, LRU memory cap
            │   ├── LiveRepository.kt      channel health, category rank, StallGuard, CopyTries
            │   ├── Downloads.kt           Android DownloadManager + local videos MediaStore
            │   ├── Sync.kt                encrypted backup/restore, QR pairing, device place sync
            │   └── Updater.kt             in-app APK download + install permission
            ├── domain/
            │   ├── Parse.kt               BDIX filename parser (ported from packages/core/src/parse.ts)
            │   ├── Catalog.kt             buildCatalog, titleKey, rows, quality rank, CAM filter
            │   ├── Stall.kt               STALL constants, StallGuard, CopyTries (ported from stall.ts)
            │   ├── LiveCats.kt            LIVE_CATS + BD_NAMES + channel group rules
            │   ├── Search.kt              fuzzy/typo tolerant, actor/director, Bangla/English/Hindi
            │   └── I18n.kt                Bangla + English UI strings
            ├── ui/
            │   ├── Theme.kt               #07070a ink, #e50914 brand, Hind Siliguri / system fonts
            │   ├── JanalaActivity.kt      edge-to-edge Compose host, predictive back, nav, insets
            │   ├── HomeScreen.kt          hero + fixed-aspect ratio rows + Continue watching
            │   ├── BrowseScreen.kt, SearchScreen.kt, TitleScreen.kt, ServersScreen.kt
            │   ├── LiveScreen.kt          categories, channel list, TV D-pad ↑↓ channel switching
            │   ├── LibraryScreens.kt      Downloads, My list, My videos
            │   ├── SettingsScreen.kt      all existing settings (player engine, langs, privacy, sync)
            │   └── Components.kt          Posters with fixed 2:3 placeholder, focus ring, press feedback
            └── player/
                ├── PlayerActivity.kt      Media3 ExoPlayer: HLS/MKV/HEVC/AC3, subs, audio, speed,
                │                          PiP, brightness/volume/seek gestures, chapters, sleep timer,
                │                          StallGuard live failover, resume position
                └── ExternalPlayer.kt      VLC / MX Player / system "Open with" handoff
```

## 2. Concurrency & RAM strategy (the actual speedup)

1. **No WebView / JS runtime / Capacitor bridge** — removes the single largest memory consumer.
2. **Bounded concurrency** with Kotlin coroutines:
   - Server probe: `Semaphore(availableProcessors.coerceIn(3, 8))`, `Dispatchers.IO`, `async` + `awaitFirst` streaming result channel (UI updates as each server answers).
   - Catalog scan: `Semaphore(2..4)` per-server workers, `SupervisorJob`, cancellation on screen/scope exit.
   - All heavy parsing (HTML/JSON/filename regex) on `Dispatchers.Default`, never main.
3. **Streaming, capped network reads**: every request has `deadlineMs`, `maxBytes`, `connectTimeout`; body parsed via streaming `BufferedSource` so a 100 MB listing can never OOM. Ported from `packages/core/src/http.ts`.
4. **Bounded caches**: `LinkedHashMap` LRU with entry + byte caps for parsed items, channels and metadata; Coil decode cache capped at `min(12% heap, 48 MB)` with crossfade disabled, 2:3 poster placeholders prevent layout shift.
5. **No >1 MB IPC/saved state**: state is held in a `ViewModel`-like `Repository` and persisted in chunked JSON files (fixes the documented Android state-kill bug).
6. **16 KB page size / Android 15+**: targetSdk 35, edge-to-edge with `WindowInsets`, `foregroundServiceType="dataSync"`, predictive back, no 4 KB-only native lib in the default build; optional libVLC flavor available for maximum codec compatibility.

## 3. Functionality parity checklist

- [x] Zero-setup auto-discovery of ~1076 known BDIX servers (bundled JSON), community directory, manual URL add, detection & `?session=` handling
- [x] 10 server connectors, one merged card per title across servers, fastest-server-first playback with failover
- [x] Bangla / English / Hindi voice search (Android `SpeechRecognizer`), actor/director & typo-tolerant search
- [x] Home rows, genres, Browse, Title detail, seasons/episodes, files, My list, Continue watching
- [x] Live TV categories, health probing, stall guard + copy switching, ↑↓ remote channel switching
- [x] Player: MKV/HEVC/AC3/HLS, external subtitles + fix/lift/style, audio/subtitle track selection,
      chapters/intro skip, speed, PiP, gestures, brightness, sleep timer, external VLC/MX handoff
- [x] Downloads (movie or single episode), My videos / "Open with Janala"
- [x] Settings (all keys), privacy toggles, backup/restore, device pairing (QR), in-app APK update
- [x] Android TV / Google TV / Fire TV (leanback launcher, D-pad focus, no touch requirement)
- [x] Same `net.janala.app` id + same signing key → updatable APK

## 4. Skills applied (emilkowalski/skills, all 17 read)

- `emil-design-eng`, `apple-design`, `gestures`, `animate-expo`: respond on press-down, 1:1 gesture
  tracking, interruptible motion, no animation for high-frequency tab switches.
- `fix-layout-shift`: fixed 2:3 poster aspect ratio and reserved skeleton space everywhere.
- `mobile-native`: edge-to-edge insets, no sticky hover, no zoom hijack, capability-based TV/phone layout.
- `improve-animations` / `choreograph` / `break-ui` / `ui-research` / `prototype` / `learn-taste` /
  `pick-ui-library` / `animation-vocabulary` / `ask-emil` / `ask-sonner` / `write-swift`: audit gates,
  worst-case Bangla text and huge-list checks, minimal dependency set, no gratuitous motion.

## 5. Signing & GitHub Actions

- Existing repo secrets are reused: `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`.
- `kotlin/app/build.gradle.kts` decodes `ANDROID_KEYSTORE_B64` to `app/janala.jks` (git-ignored) and
  signs `release` with store/pass/alias from secrets (fallback alias `janala`, matching current build).
- `versionCode = 100` (> current 50), `versionName = "1.0.0"`, same `applicationId = "net.janala.app"`.
- `.github/workflows/kotlin.yml`: unit tests → `assembleRelease` → signature verification
  (`apksigner verify --print-certs`, v1/v2/v3 aware, compared with the released APK's SHA-256
  certificate digest) + 16 KB page check → artifact `Janala-Kotlin-Android.apk`. Publishing stays
  with the owner's release workflow; existing `build.yml` is left intact so the live app is never broken.
- **Never** commit `token.txt`, keystore, or any secret to git; `token.txt` lives outside the repo in
  the workspace root with mode 600.
- **Signing setup:** A dedicated Kotlin signing key is stored as repository secrets
  `KOTLIN_ANDROID_KEYSTORE_B64`, `KOTLIN_ANDROID_KEYSTORE_PASSWORD`, `KOTLIN_ANDROID_KEY_ALIAS`
  (leaving the live app's `ANDROID_KEYSTORE_*` secrets untouched). CI asserts the built APK's
  certificate matches that key, so every Kotlin APK installs as an update over earlier Kotlin
  APKs. The original release key (`8e249322…`, held only in the release repository's secrets)
  is not reachable from the provided PAT; if you want the Kotlin APK to install directly over
  existing legacy installs, copy the original `ANDROID_KEYSTORE_*` secret values into the three
  `KOTLIN_ANDROID_KEYSTORE_*` secrets and rerun CI — the check will then confirm a match.

## 6. Delivery & rollout safety (AGENTS.md compliant)

1. Work on branch `ai/kotlin-native-rewrite` from `main`; **no direct push to `main`**.
2. Commits authored with owner identity (`Md. Mazidul Islam Mahim <mahimmazidul@gmail.com>`).
3. Open a PR; CI compiles and signs the APK; owner can install side-by-side / as an update to test
   before merging. Nothing ships to users until the owner merges.
4. Known-good rollback: existing `main` APK remains untouched and installable.

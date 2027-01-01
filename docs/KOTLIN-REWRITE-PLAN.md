# Janala Kotlin Native Rewrite — Plan & Audit (v2)

> **Goal:** Replace the Capacitor/WebView/React Android shell with a native Kotlin + Jetpack Compose app
> that is smooth on **Android 15+**, lightweight in RAM, uses bounded concurrency for heavy catalog work,
> keeps the same user-facing functionality, and installs **as an update** over the released Janala APK.
> Heavy compilation, testing, signing and release checks run in **GitHub Actions** with Gradle caching.

## 1. Audit of the existing `kotlin/` rewrite (what is broken or missing)

| Area | Finding | Fix |
|---|---|---|
| Community directory | `DirectoryClient.communityServers` calls `$directoryUrl/servers` on the update host; live API is `https://janala-catalog.janala-bd.workers.dev/v1/servers.json` (`rows`) with `X-Janala-Key` header | Use real static catalog endpoint, fallback to directory `/v1/servers`, pass app key header |
| Catalog metadata / posters | `catalogMeta()` calls a non-existent `/meta.json`; Kotlin titles get no posters | Load `/v1/search.json` (`rows.all`, ~7.3k titles) and map `janala:<titleKey>` → `Meta(poster, title, year)` |
| Version check | `directoryUrl` points to the update site (`janala.janala-bd.workers.dev`) and `/app/version.json` is correct there; conflating the two hosts breaks the directory | Separate `DIRECTORY_BASE` and `UPDATE_BASE` constants |
| Home hero | `Play` passes `url = ""` → `PlayerActivity` immediately finishes | Resolve best source and real playable file, then play (or open title) |
| Live TV | Category chips store translated labels as keys (breaks in Bangla); TV D-pad ↑↓ hijacks all list scrolling | Use stable category IDs, translate only for display; keep ↑↓ channel zapping only where appropriate |
| Settings / I18n | `shareServers` etc. missing from `I18n` (raw key shown); My List screen unreachable; privacy toggles incomplete | Add all keys, expose My List, wire all privacy & language settings |
| Player | `panelUrl` never set → live failover is a no-op; gesture overlay sits behind `PlayerView` so brightness/seek never receive touch; `onPause` pauses in PiP; `saveSpot.run()` in `onDestroy` reschedules itself; `defaultSpeed`/`defaultBrightness` unused | Real live-copy failover from repository channels, top-level gesture overlay, PiP-aware lifecycle, one-shot save, apply speed/brightness prefs, block-language prefs |
| Concurrency / RAM | `rebuildCatalog` (network + 50k merge), `buildRows` and `searchTitles` run on the main thread; `HashSet` in `walkDirectory` mutated from parallel coroutines; 8 KB chunk UTF-8 split corrupts Bangla names; `done++` race; O(n²) CMS anchor scan; full server-list JSON rewrite per scanned server | Off-main flows + bounded `Dispatchers.Default`, `ConcurrentHashMap.newKeySet`, byte-capped `ByteArrayOutputStream` decoded once, `AtomicInteger`, pre-indexed anchors, batched server persistence |
| APK signing | `kotlin.yml` prefers `KOTLIN_ANDROID_KEYSTORE_*` (a new key that does not match the live `8e249322…` cert), so the APK cannot install over existing Janala installs | Prefer the official `ANDROID_KEYSTORE_*` secrets; assert APK cert SHA-256 matches the released APK's `8e249322…` prefix; `versionCode = 100` > live `50`, same `net.janala.app` |
| CI | No separate analysis/cache strategy; workflow triggers on `ai/kotlin-native-rewrite` branch push | `analyze` (unit tests + lint + compile) and `build` (signed release + cert + 16 KB check) jobs, `gradle/actions/setup-gradle@v4` build cache, cache-read-only PRs, `main`/PR/dispatch triggers |

## 2. Architecture & bounded concurrency

1. **No WebView / JS runtime / Capacitor bridge** — removes the largest memory consumer.
2. **Bounded coroutines** (`Semaphore` 3–8 permits, `Dispatchers.IO` for network, `Dispatchers.Default` for parsing/search/rows),
   `SupervisorJob` + cancellation, streaming `onItem` callbacks so a 100 MB listing never lands in memory whole.
3. **Capped HTTP**: total `callTimeout`, `deadlineMs`, `maxBytes`, `ConnectionPool(24, 2 min)`; hard forbidden-host policy (loopback, metadata, link-local).
4. **Bounded caches**: 50k raw items (~30 MB cap), 6k channels, LRU metadata (4000) and resolved files (300), Coil memory cache ≤ 12% heap / 48 MB, crossfade off.
5. **No >1 MB IPC / saved state**: state lives in repositories, persisted as small chunked JSON files.
6. **Android 15 / 16 KB**: `compile/targetSdk 35`, `foregroundServiceType="dataSync"`, edge-to-edge insets, predictive back, no 4 KB-only `.so` in the default build (Media3/OkHttp are pure Java/Kotlin).

## 3. Functionality parity

- Auto-discovery of ~1076 bundled known BDIX servers + static community catalog + manual URL add + `?session=` detection.
- 10 server connectors, one merged card per title across servers, fastest-server-first playback with live failover.
- Bangla / English / Hindi voice search, actor/director and typo-tolerant offline search.
- Home rows, Browse / Servers, Search, Title detail, seasons/episodes/files, My list, Continue watching.
- Live TV categories, health probing, stall guard, copy switching, TV remote ↑↓ channel zapping.
- Media3 player: MKV/HEVC/AC3/HLS, audio/subtitle tracks, external subs, chapters, speed, PiP, gestures,
  brightness, sleep timer, resume, external VLC/MX handoff.
- Downloads (movie or single episode), My videos / "Open with Janala", backup/restore, QR pairing, in-app update.
- Same `applicationId` + same signing key → updatable APK.

## 4. Skills applied (`emilkowalski/skills`, all 17 read)

- `emil-design-eng` / `apple-design`: feedback on press-down, 1:1 gesture tracking, interruptible motion, no animation on high-frequency tab switches.
- `fix-layout-shift`: fixed 2:3 poster aspect ratio and reserved skeleton space.
- `mobile-native`: edge-to-edge insets, no sticky hover, capability-based TV/phone layout, real-hardware verification caveat.
- `gestures` / `improve-animations` / `choreograph`: single gesture owner, no keyframe on gesture-driven surfaces, minimal sub-300ms transitions.
- `break-ui`: worst-case long Bangla/English titles, empty catalogs, huge server/channel counts, missing metadata.
- `ui-research` / `prototype` / `pick-ui-library` / `animation-vocabulary` / `ask-emil` / `ask-sonner` / `write-swift`: audit gates, minimal dependency set, no gratuitous motion.

## 5. Signing, CI & delivery

- Official repo secrets `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` sign the release APK.
- CI verifies the v1/v2/v3 certificate via `apksigner verify --print-certs` against the released APK's `8e249322…` digest,
  and checks 16 KB `.so` alignment (or absence of `.so`).
- Gradle build cache + dependency cache through `gradle/actions/setup-gradle@v4`; tests and lint run before signing.
- Delivered directly on `main` with owner commit identity (`Md. Mazidul Islam Mahim <mahimmazidul@gmail.com>`), no extra branches.
- `token.txt` stays outside the repository (mode 600); no secrets in files, commits or logs.

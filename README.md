# Nexa — Native Android TV app for Delfan and OskolKhan

**Nexa** is the multi-server evolution of the Delfan Android TV app. It is a native Kotlin/Jetpack Compose Android TV application with two independent media-server backends:

- **Delfan** — the existing Delfan API integration, preserved with the original SharedPreferences and encrypted session files so existing installs keep their settings and account.
- **OskolKhan** — an adapter built from the verified endpoints, protobuf models and URL conventions of `original-apk/OskolKhan.apk`.

App display name: **Nexa** (applicationId is now `com.nexa.tv`, version 1.4.2 / versionCode 24). The Kotlin source namespace remains `com.delfan.tv` to avoid a risky source migration. Nexa installs as a separate Android app and does not update or replace a Delfan install; the original Delfan app `com.delfan.madp` remains separately identifiable.

- Multi-server architecture and UI: `Servers` rail item (سرورها) and Settings → سرور فعال → مدیریت سرورها. Each server has its own settings, encrypted session, catalogue, stream resolver and URL configuration; logging out of one does not affect the other.
- OskolKhan analysis and verified API surface: [`analysis/OSKOLKHAN_INTEGRATION.md`](analysis/OSKOLKHAN_INTEGRATION.md).
- OskolKhan live connectivity report (hosts, StarterOskol, startup sequence, test results, blockers): [`analysis/OSKOLKHAN_LIVE_CONNECTIVITY.md`](analysis/OSKOLKHAN_LIVE_CONNECTIVITY.md).
- OskolKhan Google authentication report (observed original flow, required Google configuration, Nexa implementation, device checklist): [`analysis/OSKOLKHAN_GOOGLE_AUTH.md`](analysis/OSKOLKHAN_GOOGLE_AUTH.md).
- OskolKhan media URL and playback pipeline report (real-link analysis, route table, urn routing, pinned TLS, verified gaps): [`analysis/OSKOLKHAN_MEDIA_PIPELINE.md`](analysis/OSKOLKHAN_MEDIA_PIPELINE.md).
- Delfan reference APK (untouched): `original-apk/Delfan.apk`. OskolKhan reference APK (untouched): `original-apk/OskolKhan.apk`.
- OskolKhan direct API is live-verified at `http://185.229.134.55/` with `Host: instantgame.ir` for health, PreLoad, catalog, detail, search, guest auth and images. The OskolKhan login screen includes Guest Login and Google Sign-In. Google Sign-In uses the official Credential Manager flow and exchanges the Google ID token only at `/init/GCredentialAuth`; it needs the `com.nexa.tv` package and APK signing fingerprint registered for the OAuth web client ID in the Google console (see the Google authentication report).
- OskolKhan media playback now uses the verified route table and pinned TLS. From a real link issued by the original app, Nexa recovered the media urn, selected a media route endpoint by base-62 group id, checked the route SPKI pin, and read the MKV through a Range request. Nexa does not use `libexo.so` or a local proxy for upstream media. Guest/unauthenticated `GetFilesV2` still returns only social YouTube trailer entries in this environment; real media files need the authorized account flow. Real-device Google login and full on-device playback are not yet verified. See the media pipeline report.

## v1.4.2 — OskolKhan route-table playback

- New: server route table (`/init/Peak/<MMddHH>X`) decoder and in-memory cache.
- New: media urn parsing (base-62 route group selector plus CDN path) and a Media3 data source that connects to the route IP with SNI/Host = route host, verifies the route SPKI pin, sends Range requests, fails over across mirrors, and streams bytes to ExoPlayer.
- New: `oskolkhan://` local playback URIs for FileV2 media urns. Delfan URLs and trailers stay on the existing default HTTP data source.
- Fixed: live `GetFilesV2` group decoding (numeric group id in tag 1), `FileV2.isDub` tag 16, added color and vurn fields.
- Security: no trust-all TLS, no unpinned TLS endpoint, no redirects on media endpoints, no invented tokens or signatures. The supplied real link, its urn and its token are not in source, tests or the APK.
- Tests added: `OskolKhanMediaRoutingTest` (12), `OskolKhanMediaDataSourceTest` (5), `OskolKhanLiveMediaTest` (2, env-gated). Focused suite: 70 tests, 0 failures, 2 skipped (live tests without env). Live gated run: 2 tests passed. Version 1.4.2 (24).

## v1.4.1 — OskolKhan Google Sign-In

- New: **Sign In with Google** on the OskolKhan login screen. It uses Android Credential Manager and Google's own account UI. Nexa never collects or stores a Google password.
- New: Google ID token exchange through the verified `POST /init/GCredentialAuth` protocol. Only the returned OskolKhan session (`carry`) is stored, in the isolated encrypted `oskolkhan_secure_session` store; the Google ID token is not stored and is never logged.
- Google sign-in is blocked over plain HTTP until the user accepts the risk; it does not change guest login or Delfan.
- Configuration: the public web client ID from the original APK is used by default and can be overridden with the `oskolkhanGoogleWebClientId` Gradle property. The `com.nexa.tv` package and APK signing SHA-1 must be registered for that client in the Google console. See [`analysis/OSKOLKHAN_GOOGLE_AUTH.md`](analysis/OSKOLKHAN_GOOGLE_AUTH.md).
- Tests added: `OskolKhanGoogleAuthTest` (5) and `GoogleLoginUiTest` (3); focused suite 51 tests, 0 failures. Version bumped to 1.4.1 (23).

## v1.4.0 — Nexa multi-server

- New: `ServersScreen` (D-pad friendly) to switch the active server, see per-server endpoint and account state, log out per server, and edit/reset each server URL with an on-screen keyboard (including URL symbol keys).
- New: `ServerManager`, `MediaServerAdapter`, OskolKhan protobuf decoders, API client, auth repository, catalogue repository and stream resolver.
- New: `analysis/OSKOLKHAN_INTEGRATION.md` with verified endpoints/protobuf tags vs assumptions and required credentials/evidence.
- Branding: app label and splash show **Nexa**; settings/about text updated; root project renamed `NexaTV`; version bumped to 1.4.0 (22). Application id is `com.nexa.tv`.
- Preserved: every Delfan screen, navigation/focus behavior, RTL/Persian localization, search, details, Media3 playback, settings, account and TVDB enrichment; existing unit/UI tests still pass.
- Tests added: `OskolKhanProtocolTest`, `ServerManagerTest`, `OskolKhanRepositoryMockTest` (mock HTTP server using the verified paths and protobuf payloads; not a live OskolKhan server).

---

# Delfan — Original Android TV Reconstruction (history below)

A new, native Android TV application for **Delfan (دلفان)**, rebuilt from the original APK's visual identity and discoverable screen structure. Built with Kotlin and Jetpack Compose, designed for a remote control and a 10-foot viewing distance, with Persian RTL typography.

- Application ID: `com.nexa.tv` (Kotlin source namespace remains `com.delfan.tv`)
- Original APK (reference only, untouched): `original-apk/Delfan.apk` (`com.delfan.madp`)
- Analysis: [`analysis/APK_ANALYSIS.md`](analysis/APK_ANALYSIS.md), [`analysis/SCREEN_INVENTORY.md`](analysis/SCREEN_INVENTORY.md), [`analysis/TECHNICAL_LIMITATIONS.md`](analysis/TECHNICAL_LIMITATIONS.md)

## What is reconstructed

| Area | Status |
|---|---|
| Delfan branding (logo, launcher icon, TV banner, blue palette, Vazir font) | From original APK assets |
| Home (featured hero, Continue Watching, latest/popular movies, updated/popular series, nostalgia, collections) | Complete |
| Side navigation menu (9 sections, D-pad focus) | Complete |
| Movies and series catalogues with genre filter chips | Complete |
| Genres, Collections, Collection detail | Complete |
| Search with Persian on-screen keyboard, live results, history | Complete |
| Movie/series details, seasons, episodes, cast, related | Complete |
| Video player (Media3/ExoPlayer, ±10s, play/pause, subtitles/audio track picker, progress) | Complete UI; plays bundled demo clip only |
| Login / registration UI | UI complete; no backend, clear "server unavailable" state |
| Account (guest state, local favorites, local watch history) | Complete for local features |
| Settings (subtitle size, autoplay flag, clear local data, language, about) | Complete |
| Support & news screen | Static info and sample notices only |

**Sample data:** all titles, descriptions, cast, seasons and episodes are demonstration data (`isSample = true`) and are labelled «داده نمونه» in the UI. Artwork is generated locally so the app looks complete offline.

**Playback:** no real stream URLs exist without the Delfan server, so every item plays a bundled, legally usable 5-second sample clip (`assets/demo/sample.mp4`, from samplelib.com) with a «پخش آزمایشی — ویدیوی نمونه» badge. Replace `DemoStreamResolver` with an API-backed `StreamResolver` to play real media.

**Auth, subscription, tickets, downloads, trailers:** require the unavailable Delfan server. The UI shows explicit unavailable states and never fakes success.

## Project structure

```
app/src/main/java/com/delfan/tv/
  MainActivity.kt            RTL host + Compose entry
  DelfanTvApplication.kt     Manual DI container (AppContainer)
  AppContainer.kt
  navigation/Routes.kt
  domain/model/Models.kt
  domain/repository/Repositories.kt
  data/SampleData.kt         Clearly marked sample catalogue
  data/SampleDelfanRepository.kt
  data/LocalSettingsRepository.kt
  data/UnavailableAuthRepository.kt
  player/DemoStreamResolver.kt
  common/Format.kt           Persian digits, durations
  ui/DelfanApp.kt            NavHost + TV side rail
  ui/theme/Theme.kt
  ui/components/             Focusable, buttons, posters, rows, keyboard
  ui/screens/                Home, Catalog, Genres, Collections, Search,
                             Details, Player, Login, Account, Settings, Support
app/src/main/res/            fonts, logo, banner, icons, theme
app/src/main/assets/demo/    sample.mp4 (demo playback)
analysis/                    APK analysis documents
.github/workflows/android-tv-build.yml
```

## Tech stack

- Kotlin 2.0.21, AGP 8.7.3, Gradle 8.11.1, JDK 17
- compileSdk 35, targetSdk 34, minSdk 23
- Jetpack Compose (BOM 2024.12.01), Material 3, Navigation Compose 2.8.5
- AndroidX Media3 ExoPlayer 1.5.1
- TV components (focus scaling, border, glow, D-pad navigation) are custom built on Compose so focus behavior and RTL are fully controlled. No WebView is used.

## Android TV configuration

- `LEANBACK_LAUNCHER` + `LAUNCHER` intent filters on `MainActivity`
- `android.software.leanback` and `android.hardware.touchscreen` declared with `required="false"`
- TV banner `res/drawable-nodpi/tv_banner.png` (320×180)
- `android:supportsRtl="true"`, UI forced to RTL in Compose
- Landscape activity, `singleTask`, handles configuration changes
- `INTERNET` / `ACCESS_NETWORK_STATE` permissions are declared for a future API, but the app runs fully offline

## Build locally

Requirements: JDK 17 and Android SDK with platform 35 and build-tools 35.0.0.

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Build with GitHub Actions (no Android Studio needed)

The workflow `.github/workflows/android-tv-build.yml` runs on pushes to `tv-rebuild`/`main`, pull requests, and manual dispatch:

1. Checkout
2. JDK 17 (Temurin)
3. Android SDK + licenses + platform 35 / build-tools 35.0.0
4. Gradle wrapper validation
5. `./gradlew assembleDebug`
6. `aapt2` check for package, label and leanback launcher
7. Upload `app-debug.apk` as artifact

How to download the APK:

1. Open the repository on GitHub → **Actions** → **Android TV Build** → latest run on `tv-rebuild`.
2. Under **Artifacts**, download **delfan-tv-debug-apk.zip**.
3. Unzip and install `app-debug.apk` on the Android TV device (e.g. with `adb install app-debug.apk` or a file manager).
4. Nexa uses application ID `com.nexa.tv`, so it installs alongside Delfan (`com.delfan.madp`) and alongside any older `com.delfan.tv` build as a separate app with separate data. Android does not treat `com.nexa.tv` as an update of `com.delfan.tv`.

Release build: run the workflow manually (**Run workflow**) or push a tag. The release job produces `delfan-tv-release.apk`. Without signing secrets it is unsigned. To sign it, add these repository secrets (never commit keys): `DELFAN_KEYSTORE_BASE64` (base64 of the keystore), `DELFAN_KEYSTORE_PASSWORD`, `DELFAN_KEY_ALIAS`, `DELFAN_KEY_PASSWORD`.

## Manual checks on a TV device or emulator

The build was verified in this environment (`assembleDebug`, `aapt2` manifest check). Runtime behavior was not observed on a TV device or emulator here. Please check on a device:

- Launch from the Android TV home row (banner and app name Nexa).
- D-pad navigation: side rail ↔ home hero ↔ rows; focus is always visible (scale + border).
- Back: player controls → close track panel/hide controls → leave player; details → previous screen; top-level sections → Home.
- RTL text and Persian digits alignment on 720p, 1080p and 4K.
- Player: OK shows controls, Left/Right moves between buttons, ±10s seeks, play/pause button and remote Play/Pause keys work, subtitle/audio panel shows the "not available for demo clip" state, leaving the player stores "ادامه تماشا".
- Login shows the unavailable message instead of a fake login.

## v1.1 redesign (branch `pre-v1.1`)

- Cinematic dark Home with a left icon rail, full-bleed hero (TVDB logo/backdrop), red primary actions, and lazy horizontal poster rows.
- Every poster card (Home rows, Continue Watching, related titles, search, catalogue, account) self-enriches from TVDB. The Delfan item appears first; TVDB artwork replaces it progressively. Visible cards load first, a few following cards are prefetched, and at most 4 TVDB enrichments run at once.
- TVDB artwork types follow the official v4 mapping: series ClearLogo 23 / Background 3 / Poster 2 / season poster 7; movie ClearLogo 25 / Background 15 / Poster 14. Banners (1, 16), ClearArt (22, 24) and unrelated-language logos are not used as logos. A missing logo shows the text title.
- Image priority is independent: poster = Delfan detail poster only (TVDB posters are never used); backdrop = TVDB background → Delfan poster → Delfan artwork; logo = TVDB ClearLogo only. Delfan fallbacks are kept in `delfanPosterUrl` / `delfanArtworkUrl`, and a failed image request steps to the next URL. Since v1.2.4 every list row hydrates its poster from the Delfan detail endpoint (`poster_url`), because list `thumbnail_url` values point to an unreachable host; hydration runs even when TVDB has no match.
- New Title Details screen for movies and series: backdrop/logo hero, metadata, local My List / Like / Dislike, direct trailer playback, season selector, and episode rows with TVDB stills, overviews, runtimes, and progress bars. Only Details requests the episode list; Home rows skip it.
- Delfan detail descriptions are parsed into original title, English title, genres, country, age rating, cast/director, and a clean story summary. Because Delfan home rows lack the original title and media type, each list item resolves its Delfan detail once before TVDB matching.
- TVDB matching is scored: TVDB ID from Delfan, exact original/English/Persian title, TVDB aliases, exact year, ±1 year, exact type, and careful prefix/similarity rules with exact year. Ambiguous top results are rejected. Cache keys are media-id based and store the TVDB ID, match score, reason, and query.
- TVDB diagnostics are logged under Logcat tag `DelfanTVDB` and shown in Settings (enabled state, auth, search/extended errors, matched counts, artwork counts, image load successes/failures). Keys and tokens are never logged.
- TVDB v4 enrichment is used only for artwork and supplementary metadata. Delfan stays the source of playback links, qualities, and account features.
- TVDB credentials are read from `TVDB_API_KEY` / `TVDB_PIN` environment variables or local Gradle properties (`tvdbApiKey` / `tvdbPin`). They are never committed. `Tvdb_api.txt` is ignored and must not be added to Git. A client-side key inside an APK can still be extracted; for a public production app use a small backend proxy that holds the TVDB key.
- Positive matches are cached for 7 days and negative results for 24 hours in memory and SharedPreferences (`delfan_tvdb_cache_v3`, including hydrated Delfan artwork URLs); in-flight requests are coalesced so one media id is not fetched twice. Coil caches artwork in memory and on disk.
- CI publishes `release/Delfan-Android-TV-v1.1.apk` as the `delfan-tv-v1.1-apk` artifact. Repository secret `TVDB_API_KEY` is required; CI refuses to build if it is missing, verifies a live TVDB login, runs the live TVDB tests, and checks the key inside the final APK with `scripts/verify_tvdb_apk.py`. Without this check an APK with `TVDB_API_KEY=""` and TVDB silently disabled could be published.
- Settings → «وضعیت TVDB» shows enabled/auth state, request/title/artwork counts, Coil fetch/decode/display counts, last TVDB and Coil errors, last success time, and a «کپی گزارش تشخیصی» button. The report contains no key, token, or full image URL. Logcat tag is `DelfanTVDB`.
- Live tests `TvdbDelfanRealChainLiveTest` and `TvdbDelfanLiveTest` run when `TVDB_LIVE_TEST=1` and `TVDB_API_KEY` are set. The real-chain test follows Delfan bootstrap → `vitrin`/`movie_list` → `detials` → `DtoParser` → TVDB search/extended/episodes → `TvdbApplier` → `ArtworkSelection` → HTTP image checks.

## v1.2.5 — bilingual search keyboard and English interface

- Search has a `FA` / `EN` switch next to the heading. The Persian keyboard layout is unchanged; English uses standard QWERTY rows with Space, Backspace, Clear and Done. Switching keeps the query and search history, moves focus to the first key, and uses `rememberSaveable` so returning from Details restores the query and keyboard language.
- Settings → **زبان رابط کاربری / Interface Language** selects Persian or English independently of **Show English Titles**. The choice is stored in SharedPreferences (`ui_language`) and applies immediately without restarting the app.
- UI strings are translated centrally in `common/UiText.kt` (`AppLocale`, `tr()`, `trf()`). The content area uses RTL for Persian and LTR for English; the outer shell and side rail stay LTR. API data (titles, names, genres, history queries) is never translated.
- Poster source rules are unchanged: main posters come only from Delfan detail data, missing posters show a placeholder, and TVDB posters are never used. Backdrops and logos still come from TVDB.

# OskolKhan APK analysis and integration notes

Reference file: `original-apk/OskolKhan.apk` (not modified). Package `com.oskolkhan.app`, version `2.0.46`, versionCode `86`. Tools used: JADX 1.5.1, `aapt2`, APK/ELF inspection, protobuf decoding, and live requests to the verified direct API.

Live results, StarterOskol details, the startup sequence and test evidence are in [`OSKOLKHAN_LIVE_CONNECTIVITY.md`](OSKOLKHAN_LIVE_CONNECTIVITY.md). Native proxy details are in [`OSKOLKHAN_NATIVE_PROXY.md`](OSKOLKHAN_NATIVE_PROXY.md). Google sign-in details are in [`OSKOLKHAN_GOOGLE_AUTH.md`](OSKOLKHAN_GOOGLE_AUTH.md).

## 1. Reference APK facts (verified)

- minSdk `24`, targetSdk `36`; TV launcher activity `com.oskolkhan.app.ui.Activities.splash`.
- Uses Retrofit/OkHttp, Square Wire protobuf models, Media3/ExoPlayer and native libraries including `libexo.so`.
- Retrofit base URL at runtime is `http://127.0.0.1:<port>/`, served by the native local proxy (`wstp`/`wstph`, `libexo.so`).
- Local port selection starts at `1180` and scans up to 200 ports. The selected port is stored in `ib5.f`.
- `am4` OkHttp interceptor adds a random per-process `x-oskol-pt` token (24 random bytes, Base64) only for `127.0.0.1`/`localhost` requests. `hg5` generates it; `Interfaces.setProxyToken` receives it. It is not OAuth `carry`.
- API paths in the APK start with `/Ca8d5/...`; the native proxy strips this prefix before forwarding upstream.
- Image/media paths use `/Ca8dA/...` through the native proxy.
- Cleartext network security config allows `instantgame.ir`.
- `libexo.so` contains DoH strings (`cloudflare-dns.com`, `dns.google`, `/dns-query?name=`) and custom headers used by the native request engine.

### 1.1 Verified direct upstream

Direct API base verified live: `http://185.229.134.55/` with `Host: instantgame.ir`.

- The public StarterOskol file maps `api.nixgame.ir` to `185.229.134.55`.
- Public DNS for `instantgame.ir` returns NXDOMAIN in this environment.
- Direct requests use **unprefixed** paths. Example: `/test/hi` returns 200 `true`; `/Ca8d5/Test/Hi` returns 404.
- Image URLs are unprefixed: `/images300/titles/J/JOa6z0.jpg` and `/images1500/titles/J/JOa6z0_bg.jpg` return 200 `image/webp`.
- HTTPS on the pinned IP presents an expired `*.instantgame.ir` certificate. Nexa uses direct HTTP for this host and does not disable TLS validation.

### 1.2 Verified API endpoints (live)

| Method | Upstream path | Verified form fields / notes |
|---|---|---|
| GET | `/test/hi` | Returns `true`. |
| GET | `/init/PreLoad` | Preload configuration: labels, bot URL, DNS hints, guest notice, version code. |
| GET | `/data/faq` | FAQ protobuf. |
| POST | `/init/tauth` | `DeviceId`, `DeviceName`, `Model`, `AndroidVersion`, `FCM` |
| POST | `/init/eauth` | `UserName`, `Password`, `DeviceId`, `DeviceName`, `Model`, `AndroidVersion`, `FCM` |
| POST | `/init/gauth` | `Token` (legacy GoogleSignIn ID token) + device fields |
| POST | `/init/GCredentialAuth` | `Token` (Credential Manager Google ID token) + device fields; invalid token probe returned 200 with empty body |
| POST | `/init/GSTAuth` | `_plh=834729`; official guest OAuth. Live: 200, 36 bytes. |
| POST | `/init/Auth` | `id`, `carry`, `DeviceId` (session refresh) |
| POST | `/init/logout` | `DeviceId` |
| GET | `/data/home/{page}` | Home sections + titles. Live page 1: 48,222 bytes. |
| GET | `/data/item/{id}` | Title summary. |
| GET | `/data/itemdetail/{id}` | Extended detail, people, recommendations, trailer. |
| POST | `/data/getmore/{endpoint}/{page}` | `_plh=834729`; pagination. |
| POST | `/operator/Search` | `Phrase`, `Type`, `IgnoreTypes`, `Page`, `_plh=834729`. |
| POST | `/operator/like` | `category`, `item`, `on`, `status` |
| POST | `/operator/watch` | `fid`, `tid`, `length`, `last`, `on` |
| POST | `/operator/SyncStuff`, `/operator/SyncStatistics` | Sync endpoints; payloads not fully decoded. |
| GET | `/UserStuff/GetFilesV2/{id}` | Nested group/file protobuf (`FileV2`). Live outside Iran: trailers group only. |
| GET | `/UserStuff/GetTracks/{id}` | Track protobuf. Live: empty for tested titles. |
| GET | `/UserStuff/adProfile` | 4-byte protobuf. |
| GET | `/srt/{Path}` | Subtitle file path. Live: 504. |
| GET | `/r/{I}`, `/r/{I}/{S}/{E}` | Subtitle parent routes. Live: 504. |
| GET | `/images300/...`, `/images1500/...` | Direct image and backdrop paths. |

### 1.3 Verified protobuf fields

- `OAuth`: `1 status`, `2 birth`, `3 contenttype`, `4 id`, `5 plan`, `6 carry`, `7 Name`, `8 Family`, `11 Age`, `12 Vip`, `13 VipLevel`, plus `9`/`10` booleans. Live guest response: `status=1`, `birth=1`, `contentType=5`, `id=1`, `Name="FREE"`, `Family="USER"`, fields `9=1`, `10=1`, `11=47`.
- `GenericTitle`: `1 id`, `2` Persian title, `3` titles, `4` year, `5` contentType, `6` genres (**packed** repeated int live), `7` countries (**packed** repeated int live), `8` rank float, `9` votes, `10` img path, `17` description, `22` isDub, `26` original title.
- `Home`: `1` repeated section, `2` hasMore. Section: `1 id`, `2 title`, `3 type`, `4 hasMore`, `5 moreEndpoint`, `6` repeated item. Live section type `99` is a notice, not a title list.
- `GetMore`: `1` repeated item, `2` hasMore, `3` total.
- `ItemDetail`: `1` countries (**packed**), `2` languages (**packed**), `3` genres (**packed**), `5` runtime, cast/director/recommendations/trailer fields.
- `TitleFilesV2`: `1` root group, `2` bool, `4` bool. Group: `3` files, `4` color (`22` = trailers in live responses). File: `1 id`, `2 urn` (YouTube URL for trailers), `11` title, `12` size, `13` extra labels.
- `PreLoad`: revision, genre/status/rating/country/language labels, `Envs`, bot URL (`https://t.me/Oskoljan_bot`), DNS list, guest notice. Live field 31 (`EnableGuestLogin`) was absent/false, but `/init/GSTAuth` works as the official guest endpoint.

## 2. What Nexa implements for OskolKhan

- `OskolKhanProtocol`: verified base URL `http://185.229.134.55/`, Host header helper, unprefixed direct paths, direct image/backdrop URLs, guest `_plh` constant.
- `ProtoWire` + `OskolKhanModels`: protobuf reader supporting varint and packed repeated ints; decoders for the messages above.
- `OskolKhanApiClient`: GET/form POST requests, Host header on the pinned IP, preload cache, OAuth/data/UserStuff/operator calls, `guestAuth()`.
- `OskolKhanAuthRepository`: independent encrypted session store; `/init/eauth` login; `guestLogin()` via `/init/GSTAuth`; `googleLogin(idToken)` via `/init/GCredentialAuth`; `/init/Auth` refresh; isolated logout. Guest, Google and password login over HTTP require explicit risk acceptance.
- `LoginScreen` / `AccountScreen`: show a Guest Login option only for the OskolKhan server, plus clear authentication and connection errors. `LoginScreen` shows **Sign In with Google** when `auth.supportsGoogleLogin` is true.
- `OskolKhanGoogleSignIn`: official Android Credential Manager `GetGoogleIdOption` flow with the public `default_web_client_id` from the original APK (`853070906281-...`). It opens Google's own account UI and never collects a Google password. The Google ID token is sent once to `/init/GCredentialAuth` and is not stored or logged.
- `OskolKhanRepository`: home rows (notice sections filtered), movies/series, get-more pagination, search, details, seasons/episodes/streams, related titles, cast and people. External trailer URLs are kept as `trailerUrl`, not as playable streams.
- `OskolKhanStreamResolver`: uses `/UserStuff/GetFilesV2/{id}`; rejects social (`Social=1`) and external YouTube/trailer entries and reports when no playable stream exists.
- Honest unsupported results: collections, favourites mutation/local sync, and genre pages that need unverified ids return empty/failure rather than fake data.

## 3. Assumptions and unverified behavior

1. **Direct HTTP** is verified for the endpoints listed in section 1.2. The native proxy is not required for catalog, search, guest auth or images. Google login requires the `com.nexa.tv` package and APK signing SHA-1 to be registered for the OAuth web client ID in the Google console; this cannot be set from source code. See `OSKOLKHAN_GOOGLE_AUTH.md`.
2. **`x-oskol-pt` is not sent.** It is a local-proxy random token, not part of the verified direct API requests. Nexa does not fabricate it.
3. **Session semantics**: subsequent data calls appear to use the stored `carry` token/server-side session. No Java code sends `carry` as an Authorization header; OAuth `carry` is passed in form fields for specific auth/user endpoints. Guest token did not change `GetFilesV2` results.
4. **Subscription/access rules**: `Vip`, `VipLevel` and `plan` are decoded and displayed as account status. Paid-session playback and error codes are unverified.
5. **Full media access**: `GetFilesV2` and `GetFilesV1` returned only social trailer entries (`Social=1`, group `Color=22`, YouTube URLs) from this environment. The endpoint takes no parameters. Geographic filtering versus account/subscription permission is unverified; an authorized account in an allowed region is required. Nexa does not bypass this.
6. **Stream URL signing**: the original app uses issued hosts and native `spike` logic in `libexo.so`. There is no public specification; it is not reproduced. Direct playback of relative file URNs is unverified.
7. **Subtitles**: `GetTracks` is decoded; `/r/` and `/srt/` return nginx 504, so subtitle wiring is not implemented.
8. **Guest UI**: Guest Login buttons are implemented in `LoginScreen` and `AccountScreen` and covered by UI and persistence tests. Guest and password login over HTTP require explicit risk acceptance.
9. **StarterOskol**: public file format decoded (`XOR 0x33` → Zstandard → `PModel.interfacess`). It is not loaded by Nexa; the direct API path does not need it.
10. **Transport security**: HTTPS on the pinned IP uses an expired `instantgame.ir` certificate. Nexa does not disable TLS validation. The default remains pinned HTTP with explicit risk gating for login/guest/Google login; a valid certificate on a resolvable domain is required for secure transport.
11. **Google session and playback**: the Java layer of the APK adds no token header to `GetFilesV2`/`GetFilesV1`; session handling may rely on the server or the native proxy. Google-authenticated `GetFilesV2`/`GetFilesV1` results and playback are unverified until tested on a real device with the dedicated account. The APK has `SetBirth`/`GetContentTypes`/`SetContentTypes` follow-up endpoints for new accounts; Nexa does not invent these values.

## 4. Remaining blockers

- Full playback files are not returned from this environment; only social trailer entries are returned for tested titles. The exact cause (geographic filtering versus account/subscription permission) is unverified.
- No authorized OskolKhan account or Iranian egress is available to test paid-session/region behavior.
- The native issued-host/`spike` playback signing is proprietary and has no public specification.
- Subtitle endpoints `/r/` and `/srt/` return nginx 504.
- HTTPS uses an expired certificate on the pinned IP; secure transport requires a valid certificate from the operator.
- The complete native load path for StarterOskol and `PreLoad.Envs`/`ns` initialization is not reconstructed. It is not needed for the verified catalog path.

## 5. Multi-server architecture summary

- `ServerType` (`DELFAN`, `OSKOLKHAN`) and `MediaServerAdapter` (`server/ServerManager.kt`) hold one server's settings, auth, remote/sample catalogue, stream resolver and config actions.
- `ServerManager` creates both adapters, persists the active server in `nexa_servers`, restores sessions in IO, and provides `adapterFor`, `active`, `setActive`, `logout(type)`, `updateConfig(type, url)`.
- Delfan adapter reuses the original `delfan_tv_prefs` and `delfan_secure_session` files so existing installs keep their data.
- OskolKhan uses `nexa_oskolkhan_prefs`, `oskolkhan_secure_session` and `oskolkhan_remote_cache`; `nexa_servers` also stores its base URL override.
- `AppContainer` exposes dynamic `settings`/`auth`/`catalogFor`/`streamsFor` for the active server. `DelfanApp` keys the navigation tree by active server so switching resets screens and recomposes with the new server's settings.
- `ServersScreen` lets the user switch server, view the current address and login state, log out of one server independently, and edit/reset each server's URL with the D-pad and on-screen keyboard.
- Shared Media3 player and normalized `MediaItem`/`Season`/`Episode`/`StreamOption` models remain unchanged; server differences stay inside the adapters and stream resolvers.

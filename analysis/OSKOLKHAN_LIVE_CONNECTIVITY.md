# OskolKhan live connectivity report

Date: 2026-12-25
Reference APK: `original-apk/OskolKhan.apk` (package `com.oskolkhan.app`, version `2.0.46`, versionCode `86`, unchanged)
Nexa branch: `freebuff/8a79746ad174832199c90074`

This report replaces the earlier statement that the OskolKhan server was unreachable. The direct upstream API is reachable from this environment and was tested live. Playback of full media files was not reachable and remains blocked by server-side access/region behavior.

## 1. Summary of results

| Area | Result | Evidence type |
|---|---|---|
| Direct API host | Verified: `http://185.229.134.55/` with `Host: instantgame.ir` | Live request |
| Health endpoint | Verified: `GET /test/hi` returns HTTP 200 `true` | Live request |
| PreLoad and bootstrap data | Verified: `GET /init/PreLoad` returns 13,913-byte protobuf | Live request + decode |
| Catalog, detail, search, pagination | Verified with live protobuf decoding | Live request + decode |
| Guest auth | Verified: `POST /init/GSTAuth` `_plh=834729` returns HTTP 200 OAuth | Live request + decode |
| Images | Verified: `/images300/...` and `/images1500/...` return HTTP 200 `image/webp` | Live request |
| Full media files | Not returned from outside Iran: only YouTube trailers group (color 22) | Live request + decode |
| Subtitles `/r/` and `/srt/` | HTTP 504 Gateway Time-out | Live request |
| Native tunnel (`wstp`/`wstph`, issued hosts, `spike`) | Not implemented independently | Static analysis |
| Authorized paid account | Not available; paid-session behavior unverified | Not performed |
| Real playback on a device | Not tested | Not performed |

## 2. Verified hosts and endpoints

### 2.1 Upstream API

The public StarterOskol file maps `api.nixgame.ir` to `185.229.134.55`. A direct HTTP request to that IP with `Host: instantgame.ir` reaches the upstream API. The same Host value is the cleartext domain listed in the APK network security config. Public DNS for `instantgame.ir` currently returns NXDOMAIN from this environment, so the pinned IP is required.

- Base URL used by Nexa: `http://185.229.134.55/`
- Host header: `instantgame.ir`
- Other host names observed in StarterOskol/bootstrap data: `api.nixgame.ir`, `www.bultanews.com`
- HTTPS on `185.229.134.55` presents a certificate for `*.instantgame.ir` that is expired. The APK permits cleartext for `instantgame.ir`. Nexa uses direct HTTP for this host and does **not** disable TLS validation anywhere.

### 2.2 Verified path behavior

Retrofit paths in the APK start with `/Ca8d5/...` because the native local proxy strips that prefix. Direct upstream requests must **not** include `/Ca8d5`.

Example: `GET /Ca8d5/Test/Hi` on the direct server returns 404, while `GET /test/hi` returns 200 `true`.

| Method | Direct upstream path | Live result | Notes |
|---|---|---|---|
| GET | `/test/hi` | 200 `true` | Health check |
| GET | `/init/PreLoad` | 200, 13,913 bytes | Protobuf `PreLoad` |
| GET | `/data/faq` | 200, 5,716 bytes | Protobuf `Faq`, 3 items |
| GET | `/data/home/1` | 200, 48,222 bytes | Protobuf `Home` |
| GET | `/data/item/{id}` | 200, 901 bytes for `1120259240` | Protobuf `GenericTitle` |
| GET | `/data/itemdetail/{id}` | 200, 2,149 bytes for `1120259240` | Protobuf detail |
| POST | `/operator/Search` | 200, 18,430 bytes | Form `Phrase`, `Type`, `IgnoreTypes`, `Page`, `_plh=834729`; 30 titles |
| POST | `/data/getmore/{endpoint}/{page}` | 200, 14,334–28,304 bytes | Form `_plh=834729`; 20 titles per page |
| POST | `/init/GSTAuth` | 200, 36 bytes | Form `_plh=834729`; official guest OAuth |
| GET | `/UserStuff/GetFilesV2/{id}` | 200 | Protobuf `TitleFilesV2`; trailers only outside Iran |
| GET | `/UserStuff/GetTracks/{id}` | 200, empty | No tracks returned for tested titles |
| GET | `/UserStuff/adProfile` | 200, 4 bytes | Protobuf |
| GET | `/r/{id}` and `/srt/...` | 504 | Gateway timeout during tests |
| GET | `/images300/titles/J/JOa6z0.jpg` | 200, 20,362 bytes `image/webp` | Direct image path |
| GET | `/images1500/titles/J/JOa6z0_bg.jpg` | 200, 53,794 bytes `image/webp` | Direct backdrop path |

`/Ca8dA/...` is a local-proxy media/image prefix. Direct requests to `/Ca8dA/images...` return 404. The live image and backdrop URLs omit that prefix.

### 2.3 Other hosts in public bootstrap data

The public kickstarter payload (README/Blogfa/Aparat → Base64 → Brotli → `PModel.hellix` → `PModel.hell`) contains these additional host/IP pairs:

- `edge05.556512.ir.cdn.ir` / `193.151.157.135`
- `gworker.sbs` / `185.143.233.235`
- `www.bultanews.com` / `172.67.135.195`
- `api.upera.tv` / `185.187.101.223`
- `b1.0cd.ir` / `5.160.47.202`
- `7jp.ir` / `185.187.101.124`

These are bootstrap/routing candidates from public starter data. They were not all tested as API endpoints. `185.229.134.55` is the verified API host.

## 3. StarterOskol format and purpose

A public StarterOskol file was obtained (`OskolKhan-Login-v2.0.37-WAR.bin`, 25,081 bytes). It is not a plain JSON, XML or text configuration file.

Verified decoding steps:

1. File starts with magic bytes `1b 86 1c ce`.
2. XOR every byte with `0x33` → Zstandard magic `28 b5 2f fd`.
3. Zstandard decompression → 47,772-byte protobuf `PModel.interfacess`.
4. Decoded fields include `key=188`, `interupt=1`, `hash=4291641998920254869`, `TimeStamp=639113002440175896`.
5. The decoded model contains 70 XOR-decoded `HsN` host names, 17 interface groups, 597 stack entries and 488 `Cpis` hashes.

The file is version-specific (`2.0.37` in the file name) and contains public initialization/routing data: host names, interface groups and stack definitions. It is not a user account, token or paid-session file.

The original APK references the same obfuscated model/interface family (`PModel.interfacess`, `Interfaces`, `HsN`, `initenv`, `initns`, `initStack`). The APK does not appear to read this file from a user-visible storage path in the inspected code; the exact in-app file load path and the relationship between every field and "PreLoad" were not fully recovered. The verified relationship is:

- StarterOskol supplies initialization/routing data (hosts, interface groups, stack entries) at the network layer.
- `/init/PreLoad` supplies runtime data from the live server, including `Envs` and `ns` values, which the app passes to native `Interfaces.initenv` and `Interfaces.initns`.
- Both feed the native proxy setup; the direct HTTP path in Nexa needs neither the starter file nor the native proxy for the verified catalog endpoints.

No StarterOskol contents were invented or fabricated for Nexa.

## 4. Startup and bootstrap sequence

### 4.1 Original APK (verified from static analysis and live API behavior)

```
Splash activity
  └─ start native services wstp (WebSocket proxy) and wstph (HTTP proxy)
      └─ choose local port: try 1180, scan up to 200 ports; store in ib5.f
      └─ native init/initenv/initns/initStack/initZero
      └─ load proxy configuration:
           ├─ StarterOskol/bootstrap routing data (hosts, interface groups)
           ├─ random 24-byte x-oskol-pt token (hg5, SecureRandom, Base64)
           └─ native DoH resolver data (cloudflare-dns.com, dns.google,
              /dns-query?name=)
  └─ Retrofit base URL = http://127.0.0.1:<port>/
  └─ OkHttp interceptor am4 adds x-oskol-pt only for 127.0.0.1/localhost
  └─ GET /Ca8d5/init/PreLoad  (local proxy strips /Ca8d5 and forwards)
       ├─ Envs        → Interfaces.initenv()
       ├─ ns          → Interfaces.initns() when length > 6
       ├─ EnableProxyForIR / EnableProxyForNonIR → native routing mode
       └─ genres, labels, bot URL, DNS hints, guest notice
  └─ native proxy resolves upstream through issued hosts / DoH and forwards
  └─ API requests: /Ca8d5/data/home/1, /Ca8d5/operator/Search, ...
  └─ images/media: /Ca8dA/images300/..., /Ca8dA/images1500/..., signed issued-host URLs
  └─ protobuf responses decoded by generated Wire models
```

### 4.2 Nexa after this change

```
ServerManager / OskolKhanAuthRepository.restore()
  └─ OskolKhanApiClient uses base URL http://185.229.134.55/
      └─ adds Host: instantgame.ir when base host is the pinned IP
      └─ uses unprefixed paths (/init/PreLoad, /data/home/1, ...)
  └─ PreLoad, home, item, itemdetail, search, getmore, files, tracks
  └─ ProtoWire decodes varint and packed repeated int fields
  └─ OskolKhanRepository filters non-title sections and trailers
  └─ images: /images300/...jpg and /images1500/..._bg.jpg on the same base
  └─ guest login: POST /init/GSTAuth with _plh=834729
  └─ stream resolver rejects external (YouTube) entries and reports no playable link
```

### 4.3 Difference table

| Step | Original APK | Nexa now |
|---|---|---|
| Local native proxy | Yes, `libexo.so` on 127.0.0.1:1180+ | No; direct HTTP |
| `x-oskol-pt` header | Random per-process token, local requests only | Not sent (not fabricated) |
| StarterOskol loading | Native/bootstrap data | Not needed for direct API; not implemented |
| PreLoad `Envs`/`ns` to native | Yes | PreLoad decoded and cached; native init not present |
| DoH resolution | In native proxy | System DNS + pinned IP |
| Direct API host | Hidden behind proxy | Verified `185.229.134.55` + Host `instantgame.ir` |
| `/Ca8d5` prefix | Stripped by proxy | Not used; direct unprefixed paths |
| `/Ca8dA` image prefix | Local proxy | Not used; direct `/images300`, `/images1500` |
| Guest auth | `/init/GSTAuth` | `guestAuth()` / `guestLogin()` implemented and tested |
| Packed repeated ints | Generated Wire handles them | `ProtoWire.forEachInt()` handles them |
| Full-stream URL signing (`spike`, issued hosts) | Native proxy | Not implemented; playback unverified |

## 5. libexo.so findings (static)

- Files: `lib/arm64-v8a/libexo.so` (13,418,208 bytes) and `lib/armeabi-v7a/libexo.so` (9,887,880 bytes). No x86/x86_64 build.
- Exported `JNI_OnLoad`; package-specific JNI classes `com.oskolkhan.app.services.Interfaces` and `com.idm.interfaces`.
- Native methods: `init`, `initenv`, `initns`, `initStack`, `initZero`, `setPath`, `setHash`, `setProxyToken`, `noteIssuedHost`, `createRequest`, `executeRequest`, `getResponseBody`, `getResponseCode`, `getResponseHeaders`, `cancelRequest`, `cleanupRequest`, `hasRoutingConfig`, `getProxyMetrics`, `getProxyDiagnostics`, `nativeStart`, `nativeStop`.
- Source paths embedded in strings include `Server/AsyncServer.cpp`, `Server/AsyncServerWrite.cpp`, `wstp/wstp.cpp`, `wstp/wstph.cpp`, `Modules/ThumbEngine.cpp`.
- DoH strings: `cloudflare-dns.com`, `dns.google`, `/dns-query?name=`, `doh/1`.
- Custom headers found: `x-amz-expires`, `x-cdn-i`, `x-content-type-options`, `x-expires`, `x-forwarded-for`, `x-frame-options`, `x-gzip`, `x-hash-i`, `x-oskol-pt`, `x-regx-i`, `x-u`, `x-ver-i`, `x-xss-protection`.
- `x-oskol-pt` is a random 24-byte `SecureRandom` value encoded as Base64, generated once per process in `hg5` and passed to `Interfaces.setProxyToken`. It is not OAuth `carry`. The app interceptor adds it only for localhost requests.
- The native library is proprietary and has no visible redistribution license or SDK terms. Nexa does not copy or load it, and does not fabricate `x-oskol-pt`.

## 6. Why the previous Nexa implementation failed

1. **Dead default host.** `http://instantgame.ir/` does not resolve in public DNS. The working host is the pinned IP `185.229.134.55` with `Host: instantgame.ir`.
2. **Wrong path prefix.** Nexa sent `/Ca8d5/...` to the server. That prefix is removed by the native local proxy. Direct requests need unprefixed paths and returned 404 with the prefix.
3. **Wrong image prefix.** Nexa used `/Ca8dA/images300/...`. That prefix is also local-proxy only. Direct server image paths are `/images300/...` and `/images1500/...`.
4. **Packed protobuf fields were not decoded.** Live `GenericTitle` uses packed repeated ints for genres/countries, and `ItemDetail` uses packed repeated ints for countries/languages/genres. `ProtoReader.readInt()` expected unpacked varints only, so those lists were empty.
5. **Home notice section became a bogus title.** The live home notice section has type 99 and no real title, but older mapping decoded it as a title with id 0 and broken strings.
6. **Trailers were treated as playable streams.** `GetFilesV2` currently returns a YouTube trailers group (group color 22) for tested titles. Nexa passed those external URLs to the resolver instead of treating them as trailers.
7. **Guest auth was not exposed in the repository.** The verified `POST /init/GSTAuth` flow was missing.
8. **Native playback signing is still absent.** The app normally builds playback URLs through the native proxy and issued hosts. That path remains unimplemented.

## 7. Implementation changes in Nexa

- `OskolKhanProtocol.kt`
  - `DEFAULT_BASE_URL = "http://185.229.134.55/"`, `UPSTREAM_HOST = "instantgame.ir"`.
  - `hostHeaderFor(baseUrl)` returns `instantgame.ir` for the pinned IP.
  - All API paths changed to direct unprefixed paths.
  - Added `PATH_GST_AUTH`, `PLH`, and external-URL helper.
  - Corrected poster/backdrop URLs to `/images300/...jpg` and `/images1500/..._bg.jpg`.
- `OskolKhanApiClient.kt`
  - Adds the Host header for the pinned IP.
  - Added `guestAuth()` using `POST /init/GSTAuth` and `_plh=834729`.
- `OskolKhanAuthRepository.kt`
  - Added `guestLogin()` that stores the returned guest session in the existing isolated session store.
  - Requires explicit HTTP risk acceptance before requesting a guest session over plain HTTP.
  - Stores the full display name (`name` + `family`) so restored sessions match live state.
- `LoginScreen.kt` / `AccountScreen.kt`
  - Added the Guest Login option for OskolKhan only (`supportsGuestLogin`).
  - Shows clear authentication and connection errors.
- `OskolKhanApiClient.kt`
  - Maps DNS, connect, timeout and TLS failures to clear user-facing errors.
- `ProtoWire.kt`
  - Added `forEachInt()` for unpacked (wire type 0) and packed (wire type 2) repeated int fields.
- `OskolKhanModels.kt`
  - `OkTitle` genres/countries and `OkDetail` countries/languages/genres now decode packed fields.
  - `OkFile` decodes tag 14 (`Social`); social entries and external URLs are treated as trailers.
- `OskolKhanRepository.kt`
  - Filters home sections with no valid title/id (drops notice section).
  - Filters external `http(s)` file URNs out of playback streams.
  - Sets `trailerUrl` from the detail trailer or the first external trailer file.
  - Sets `statePlay` only when a non-external file exists.
- `OskolKhanStreamResolver.kt`
  - Rejects social and external YouTube/trailer URLs as playable streams and returns a clear error.
- Tests updated/added in `OskolKhanProtocolTest.kt`, `OskolKhanRepositoryMockTest.kt`, `ServerManagerTest.kt` and `GuestLoginUiTest.kt`.

No Delfan network code, account data, or reference APK was changed. Package remains `com.nexa.tv`.

## 8. Test plan and actual status

### 8.1 Static analysis
Completed:
- APK manifest, resources, network config, DEX call graph, JNI names, ELF symbols, native strings.
- StarterOskol decode and public bootstrap decode.
- Protobuf field mapping against live responses.

### 8.2 Mock-server tests
Command run:

```sh
TVDB_API_KEY=local-build-verification-placeholder ./gradlew testDebugUnitTest \
  --tests 'com.delfan.tv.data.oskolkhan.*' \
  --tests 'com.delfan.tv.server.ServerManagerTest' --console=plain
```

Result: **BUILD SUCCESSFUL**. 43 tests, 0 failures, 0 errors, 0 skipped (focused run including guest UI and Delfan regression tests):
- `OskolKhanProtocolTest`: 8
- `OskolKhanRepositoryMockTest`: 8
- `OskolKhanNativeProxyTest`: 5
- `ServerManagerTest`: 8
- `GuestLoginUiTest`: 2
- `DelfanProtocolTest`: 7
- `DelfanRemoteStreamResolverTest`: 5

The tests cover host-header helper, unprefixed paths, direct image URLs, packed repeated ints, social-trailer decoding, guest auth request/persistence/restore, HTTP-risk gating, guest UI success and error display, notice-section filtering, trailer-only file handling, stream rejection, and Delfan protocol/playback resolver regressions.

### 8.3 Public endpoint tests
Completed from this environment (outside Iran):
- DNS: `instantgame.ir` NXDOMAIN; direct IP works.
- `GET http://185.229.134.55/test/hi` with `Host: instantgame.ir` → 200 `true` (rechecked 2026-12-25).
- `GET /init/PreLoad` → 200, 13,913 bytes.
- `GET /data/faq`, `/data/home/1`, `/data/item/1120259240`, `/data/itemdetail/1120259240` → 200, decoded.
- `POST /operator/Search` → 200, 30 titles.
- `POST /data/getmore/...` → 200, 20 titles.
- `POST /init/GSTAuth` → 200, 36-byte OAuth (rechecked 2026-12-25).
- `GET /images300/...` and `/images1500/...` → 200 `image/webp`.
- `GET /UserStuff/GetFilesV2/{id}` → 200, trailers-only group.
- `/r/` and `/srt/` → 504.

### 8.4 Authorized-session tests
Not performed. No paid OskolKhan account is available. No credentials or tokens were forged.

### 8.5 Playback tests
Not performed with real media. The API did not return a playable media URL from this environment. No playback success is claimed.

## 9. Remaining blockers

1. **Full media access is server-side filtered.** For all tested titles, `GetFilesV2` and `GetFilesV1` returned only social trailer entries (`Social=1`, group `Color=22`, YouTube URNs). Real stream files were not returned. See section 11.2 for the cause analysis.
2. **Paid/authorized session and Iranian egress are not tested.** An authorized account in an allowed region is required to separate geographic filtering from account/subscription filtering.
3. **Native playback signing not implemented.** The issued-host and `spike` URL generation inside `libexo.so` is proprietary and not publicly documented. See section 11.4. Direct relative-URL playback is untested.
4. **Subtitle endpoints time out.** `/r/{id}` and `/srt/{path}` return nginx 504. See section 11.3.
5. **Secure transport is not available on the pinned host.** HTTPS presents an expired certificate. Guest login and password login are blocked over HTTP until explicit risk acceptance. See section 11.5.
6. **StarterOskol full load path is not implemented.** It is not needed for the verified direct API path. It would be needed only for a full independent reimplementation of the native routing/bootstrap layer.
7. **Real-device playback is not tested.** No playable URL was returned, so no playback success is claimed.

## 10. Required input to close the remaining gaps

- The dedicated test Google account used through Google's sign-in UI on a real Android TV device, plus registration of the `com.nexa.tv` package and APK signing SHA-1 for the OAuth web client ID (see `OSKOLKHAN_GOOGLE_AUTH.md`).
- An authorized OskolKhan test session used in an allowed region (never committed) to verify real `GetFilesV2` responses and playback.
- Or public technical documentation/permission for the native issued-host and `spike` protocol.
- A working subtitle endpoint or a sample title that returns tracks.
- A valid TLS certificate on a resolvable domain (or on the IP) if secure transport is required from the operator.

## 11. Follow-up: guest UI, trailer-only cause, subtitle 504 and transport security (2026-12-25)

### 11.1 Guest login UI and session isolation

- `LoginScreen` shows **Guest Login (No Account)** only when `auth.supportsGuestLogin` is true. `AccountScreen` also shows a Guest Login button in the signed-out state.
- Both buttons call `AuthRepository.guestLogin()`, which reaches `OskolKhanAuthRepository.guestLogin()` and the verified `POST /init/GSTAuth` request with `_plh=834729`.
- Guest login is blocked on plain HTTP until the user accepts the HTTP risk. The error is shown in the login screen and no request is sent.
- The guest session is stored in `oskolkhan_secure_session`; Delfan uses `delfan_secure_session`. Restore and logout tests confirm that the stores stay independent.
- The stored display name includes both `Name` and `Family`, so a restored guest shows `FREE USER` like the live login state.
- `GuestLoginUiTest` verifies the button click, the GSTAuth request, the stored session and the blocked-HTTP error. `ServerManagerTest` verifies guest session restore and independent Delfan storage.

### 11.2 Why GetFilesV2 returns only YouTube trailer groups

Live response evidence for `GET /UserStuff/GetFilesV2/112267998` (2,891 bytes):

- Root group field 4 = `22`.
- 16 files. Each file has field 14 = `1` (`Social`), field 2 = `https://www.youtube.com/watch?v=...`, field 10 = `10`, field 11 = a trailer title, field 13 = labels such as `تریلر` / `رسمی`.
- `GetFilesV1/112267998` (2,907 bytes) returns the same 16 social YouTube entries plus extra metadata. No non-social file was present in either version.
- Title `1120259240` returns one social entry (187 bytes) with the same pattern.

APK evidence:

- `tj7.f(long)` is `GET /UserStuff/GetFilesV2/{id}` and `tj7.g(long)` is `GET /UserStuff/GetFilesV1/{id}`. They take only the path id; there are no form or query parameters.
- `FileV2` tag 14 is `Social`. The app's `mh1` checks `fileV2.getSocial()`; social entries go to the trailer lookup (`rt4.h(..., "trailer", ...)`), while non-social entries open the player.
- `GetFilesV2` is therefore expected to contain `Social=1` entries for trailers. Those entries are not playable full-media files.

Cause conclusions:

| Candidate cause | Result |
|---|---|
| Missing request parameters in Nexa | Ruled out. The APK sends no parameters for this endpoint. |
| Missing guest token in Nexa | Not the cause of the list. The direct request with no session and with the guest token returned the same social entries. The Retrofit contract does not pass `carry` here. |
| Native playback signing | Not the cause of the missing list. Signing is applied after a file entry exists to build a playable URL. It remains a blocker for playback. |
| Geographic/IP filtering | Possible and unverified. This environment is outside Iran and cannot test an Iranian egress. No geo headers were forged. |
| Account/subscription permission | Possible and unverified. No authorized account is available. The server may also tie permission to proxy/session state that direct HTTP does not reproduce. |

Confirmed: the server filters the file list and returns only social trailer entries to this environment. The exact split between geographic filtering and account/subscription permission cannot be proven without an authorized Iranian session. Nexa does not bypass either restriction.

### 11.3 `/r/` and `/srt/` 504 responses

- `SidecarPrefetchWorker` calls `/r/{id}?C=0` or `/r/{id}/{S}/{E}?C=0` to get `SubTitleParent`. It selects a sidecar entry (language tag 8 or 254) and then calls `/srt/{Path}` to fetch the subtitle text.
- Live checks: `/r/112267998?C=0` → 504 nginx in 0.49 s; `/r/112267998/1/1?C=0` → 504 in 0.49 s; `/srt/test` → 504 nginx after about 12.5 s; `/r/1120259240` → 504.
- These are subtitle routes, not stream resolution routes. The upstream subtitle service is unavailable or timing out from this environment. No subtitle success is claimed.

### 11.4 `spike` and issued-host playback signing

Decompiled `rb.java` shows the playback URL construction:

1. The file URN is normalized with `py1.j`.
2. `py1.f(100)` generates a random alphanumeric string from `SecureRandom`; it is split into 60-character chunks and joined with `.`.
3. That value is combined with `new String(py1.k(ib5.i().getSalt().w(), 69), tg0.a)` using `py1.k` (XOR with 69). The salt comes from server `PreLoad` data.
4. `Interfaces.spike("/" + j, issuedHost)` and `Interfaces.spike("PalangOskol" + py1.f(200) + "PalangOskol", issuedHost)` produce two URL segments.
5. The player URL is `http://{issuedHost}:{port}/{spike1}/{spike2}/{file}`. The issued host is passed to `Interfaces.noteIssuedHost` and saved in `proxy_issued_hosts`.

`Interfaces.spike` and `noteIssuedHost` are native methods implemented in `libexo.so`. There is no public specification or redistribution license. The issued host and salt are dynamic. The signing cannot be implemented from verified public protocol information; it needs the undocumented native algorithm or operator documentation/permission. Nexa does not fabricate `spike` signatures.

### 11.5 Security review of the HTTP/IP upstream

- The verified direct API uses plain HTTP. Requests and responses are not encrypted or authenticated at the transport layer. Catalog and image requests need no session; login and guest login return a session token (`carry`).
- HTTPS test: `https://185.229.134.55/test/hi` and `https://185.229.134.55/init/GSTAuth` with `Host`/SNI `instantgame.ir` return HTTP 200 when certificate validation is ignored for the test only. The certificate is issued for `instantgame.ir` by Let's Encrypt E5 and expired on 2025-03-11. Public DNS for `instantgame.ir` is NXDOMAIN.
- Android system TLS validation rejects the expired certificate. Nexa does not disable TLS validation or pin the expired certificate. HTTPS can be used when the user configures a valid HTTPS address; the auth repository already allows HTTPS without the HTTP risk flag.
- Mitigation in Nexa: password login, session refresh and guest login are blocked over HTTP until the user explicitly accepts the risk. Guest login now follows this rule. URLs are redacted in logs; passwords and tokens are never logged. The guest session is stored in encrypted storage (`SecureSessionStore` / `EncryptedSharedPreferences`, with memory-only fallback if encryption is unavailable).
- Required from the operator for secure transport: a valid certificate on a resolvable domain (or a valid certificate for the IP). The expired certificate on the pinned IP is not safe to use.

## 12. Follow-up: Google Sign-In flow (2026-12-25)

### 12.1 Original APK flow

- `AuthActivity` creates `GetGoogleIdOption` with `setFilterByAuthorizedAccounts(false)`, `setServerClientId(default_web_client_id)` and `setAutoSelectEnabled(false)`; `default_web_client_id` is public (`853070906281-662g6ir7rfn38p0lddgq22idjn6tuse9.apps.googleusercontent.com`).
- Credential Manager returns a Google ID token. `AuthActivity.l(mo2)` accepts only `GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL`, parses the token, and calls `q(token)`.
- `q(token)` calls `POST /init/GCredentialAuth` with form fields `Token`, `DeviceId`, `DeviceName`, `Model`, `AndroidVersion`, `FCM` (`dk.d`). The legacy GoogleSignIn path calls `POST /init/gauth` with the same fields (`dk.g`).
- Both return protobuf `OAuth`. The returned `carry` is the OskolKhan session. `AuthActivity.j()` stores the OAuth in ObjectBox key `AuthInfo` and passes id/contentType/plan/VIP to the native proxy. The Google ID token itself is not stored.
- New accounts can get `birth=false` or `contentType=0`; the APK has `SetBirth`, `GetContentTypes` and `SetContentTypes` endpoints for those steps. Nexa does not invent these values.
- Full report: `OSKOLKHAN_GOOGLE_AUTH.md`.

### 12.2 Live probes

The pinned direct API was probed with invalid Google tokens (no real account used):

- `POST /init/GCredentialAuth` with `Token=not-a-real-google-token` and device fields → HTTP 200, empty body.
- `POST /init/gauth` with the same invalid token → HTTP 200, empty body.
- `POST /init/Auth` with guest `id=1`, `carry=HA0YDR0=` and a test `DeviceId` → HTTP 200, OAuth protobuf with guest profile fields and `Vip=1`, `VipLevel=1` in that response.
- Sending guest `carry`, `id`, `token` or `Authorization` in headers or query to `GetFilesV2` did not change the 2,891-byte trailer-only response.

No real Google token was obtained. No authenticated content or playback is claimed.

### 12.3 Nexa implementation and tests

- Added official Credential Manager Google Sign-In in `LoginScreen` for OskolKhan (`google-login-button`). It opens Google's own account UI and never collects a Google password.
- `OskolKhanAuthRepository.googleLogin(idToken)` sends `POST /init/GCredentialAuth` only after the HTTP risk flag is accepted; it stores only the returned OskolKhan OAuth session in `oskolkhan_secure_session`. The Google ID token is not stored or logged.
- Dependencies added: `androidx.credentials:credentials:1.6.0`, `androidx.credentials:credentials-play-services-auth:1.6.0`, `googleid:1.2.0` (minSdk 23 compatible).
- Focused tests: **51 tests, 0 failures, 0 errors**. New tests: `OskolKhanGoogleAuthTest` (5) and `GoogleLoginUiTest` (3). Guest and Delfan tests still pass.
- Required Google console setup: Android OAuth client for package `com.nexa.tv` with the APK signing SHA-1 under the project that owns the web client ID. Debug APK built here: SHA-1 `F5:ED:CE:1D:67:D3:C3:09:15:A8:F8:7A:AC:5B:F2:72:6F:FD:B6:7F`. Local rebuilds use a different debug key. Details in `OSKOLKHAN_GOOGLE_AUTH.md`.

### 12.4 Still unverified

- Whether Google Play services accepts the `com.nexa.tv` registration and returns a Google ID token on the Android TV device.
- Whether `/init/GCredentialAuth` accepts the token for the dedicated account and what `birth`/`contentType`/VIP values it returns.
- Whether Google login changes `GetFilesV1`/`GetFilesV2` from trailer-only to full media entries. This must be tested on the real device.
- How the session is attached to `GetFilesV2` (no token header exists in the APK Java layer).
- Playback URL resolution, native `spike`/issued-host metadata and Media3 playback.

## 13. Update 2026-12-25 (v1.4.2): real media URL and playback transport

A real media link issued by the original app changed the playback conclusion. See `analysis/OSKOLKHAN_MEDIA_PIPELINE.md` for the full report.

- The original app's "copy/open link" URL is a local-proxy link on port 1221 with a random host and `spike`-obfuscated urn path. It is not a direct CDN URL.
- Reversing `spike` with the link host yields the media urn `<routeGroup>/<cdnPath>/<file>`. The route table (`/init/Peak/<MMddHH>X`) was fetched live and mapped that group to CDN endpoints.
- A pinned TLS Range GET to the route IP with SNI = Host = route host returned `206`, `Content-Range`, and an MKV/EBML body (`1a 45 df a3`). One mirror returned 404; another returned 206. HEAD returned `200` with `Accept-Ranges: bytes`. No cookies, authorization header, referer or signature were used.
- The CDN certificate is expired (Sep 2025), so CA validation fails. The original app uses pin-only TLS with the SPKI pin from the route table. Nexa uses the same pin check and does not accept unpinned TLS.
- Nexa now resolves urns with the server route table and pinned TLS data source (v1.4.2). Guest/unauthenticated `GetFilesV2` still returns only social YouTube trailers; files for an authorized account must be tested on a real device after Google sign-in.

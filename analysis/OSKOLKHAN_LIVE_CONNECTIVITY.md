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
- `ProtoWire.kt`
  - Added `forEachInt()` for unpacked (wire type 0) and packed (wire type 2) repeated int fields.
- `OskolKhanModels.kt`
  - `OkTitle` genres/countries and `OkDetail` countries/languages/genres now decode packed fields.
- `OskolKhanRepository.kt`
  - Filters home sections with no valid title/id (drops notice section).
  - Filters external `http(s)` file URNs out of playback streams.
  - Sets `trailerUrl` from the detail trailer or the first external trailer file.
  - Sets `statePlay` only when a non-external file exists.
- `OskolKhanStreamResolver.kt`
  - Rejects external YouTube/trailer URLs as playable streams and returns a clear error.
- Tests updated/added in `OskolKhanProtocolTest.kt` and `OskolKhanRepositoryMockTest.kt`.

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

Result: **BUILD SUCCESSFUL**. 26 tests, 0 failures, 0 errors, 0 skipped:
- `OskolKhanProtocolTest`: 7
- `OskolKhanRepositoryMockTest`: 7
- `OskolKhanNativeProxyTest`: 5
- `ServerManagerTest`: 7

The new tests cover host-header helper, unprefixed paths, direct image URLs, packed repeated ints, guest auth request/persistence, notice-section filtering, trailer-only file handling, and stream rejection.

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

1. **Full media access is region/account restricted.** For all tested titles, `GetFilesV2` returned only the trailers group (`GroupInfoV2.Color=22`, YouTube URNs). Real stream files were not returned. This is a server-side access/region limitation. Nexa does not bypass it.
2. **Paid/authorized session not tested.** An authorized account in an allowed region is required to test real streams.
3. **Native playback signing not implemented.** The issued-host and `spike` URL generation inside `libexo.so` is proprietary and not independently recovered. Direct relative-URL playback is untested.
4. **Subtitle endpoints time out.** `/r/{id}` and `/srt/{path}` returned 504 during tests.
5. **Guest login UI is not added.** `guestLogin()` is implemented in the client and auth repository and covered by a mock test, but no new button was added to the shared login/account screens. Catalog and images work without a session.
6. **StarterOskol full load path is not implemented.** It is not needed for the verified direct API path. It would be needed only for a full independent reimplementation of the native routing/bootstrap layer.

## 10. Required input to close the remaining gaps

- An authorized OskolKhan test session used in an allowed region (never committed) to verify real `GetFilesV2` responses and playback.
- Or public technical documentation/permission for the native issued-host and `spike` protocol.
- A working subtitle endpoint or a sample title that returns tracks.
- Confirmation of the intended guest-login entry point in Nexa's shared UI, if a visible guest button is wanted.

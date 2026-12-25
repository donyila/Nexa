# OskolKhan native proxy investigation

Date: 2026-12-23. Phase 2 deep investigation. Updated 2026-12-25 with live API findings.

> Update: the direct upstream API is reachable at `http://185.229.134.55/` with `Host: instantgame.ir`. The native proxy findings below remain valid for the original app, but Nexa now uses the direct API for catalog, search, guest auth and images. See `analysis/OSKOLKHAN_LIVE_CONNECTIVITY.md` for live evidence and remaining playback blockers.

## Scope and method

This report is based on static analysis of the APK and live requests to the verified direct API. No user credentials were used.

Reference file: `original-apk/OskolKhan.apk` (not modified).

Tools used:
- APK unzip and resource inspection.
- JADX 1.5.1 decompilation.
- ELF inspection with `readelf`, `objdump`, and `strings`.
- Comparison with the existing Nexa OskolKhan adapter.

## 1. Exact findings about libexo.so

File locations in the APK:
- `lib/arm64-v8a/libexo.so` (13,418,208 bytes, SHA-256 `7bec60c88c78ff5bfda019508d2f2e0c0e7c52569d5c9b58b7e5621642de2d22`)
- `lib/armeabi-v7a/libexo.so` (9,887,880 bytes, SHA-256 `27cdf53fb28d110a3705b039f42c46af0837160a1254efb100852c9c97b5ed9d`)

ELF properties:
- Stripped shared objects.
- ARM64 and 32-bit ARM only. No x86 or x86_64 build is present.
- Dynamic dependencies: `libz.so`, `libdl.so`, `libandroid.so`, `libc.so`, `libm.so`, plus `libc++_shared.so` from the APK.
- `JNI_OnLoad` is exported.
- Public JNI methods use package `com.oskolkhan.app...`, mainly `com.oskolkhan.app.services.Interfaces` and `com.idm.interfaces`.
- The library is a native HTTP/WebSocket proxy and request engine. Source paths embedded in strings include:
  - `D:/AndroidProject/OskolJan/app/src/main/cpp/Server/AsyncServer.cpp`
  - `D:/AndroidProject/OskolJan/app/src/main/cpp/Server/AsyncServerWrite.cpp`
  - `D:/AndroidProject/OskolJan/app/src/main/cpp/wstp/wstp.cpp`
  - `D:/AndroidProject/OskolJan/app/src/main/cpp/wstp/wstph.cpp`
  - `D:/AndroidProject/OskolJan/app/src/main/cpp/Modules/ThumbEngine.cpp`

Verified native methods include:
- `init`, `initenv`, `initns`, `initStack`, `initZero`
- `setPath`, `setHash`, `setProxyToken`, `noteIssuedHost`
- `createRequest`, `executeRequest`, `getResponseBody`, `getResponseCode`, `getResponseHeaders`, `cancelRequest`, `cleanupRequest`
- `hasRoutingConfig`, `getProxyMetrics`, `getProxyDiagnostics`
- `nativeStart` and `nativeStop` for `wstp` and `wstph`

The library also contains DoH and resolver strings:
- `cloudflare-dns.com`
- `dns.google`
- `/dns-query?name=`
- `doh/1`
- "Bad Gateway - Invalid Upstream Headers"
- "Service Unavailable - DNS Resolve Failed"

This confirms that DNS-over-HTTPS is part of the native proxy.

## 2. How the native proxy works

Verified application-side behavior:
- The app starts two native proxy services:
  - `com.oskolkhan.app.service.wstp` (WebSocket proxy)
  - `com.oskolkhan.app.service.wstph` (HTTP proxy)
- `wstp.startSafe()` tries port `1180` by default and scans up to 200 ports.
- `wstph` uses the same port pattern.
- The selected port is stored in `ib5.f`.
- Retrofit is pointed at `http://127.0.0.1:<port>/`.
- Image and media requests use `http://127.0.0.1:<port>/Ca8dA/...`.
- API requests use paths under `/Ca8d5/...`.
- An OkHttp interceptor (`am4`) adds `x-oskol-pt` to requests whose host is `127.0.0.1` or `localhost`.
- The `x-oskol-pt` value is a random 24-byte value generated with `SecureRandom` and encoded as Base64. It is generated once per process in `hg5`.
- A second interceptor redirects a request from the default port (`8080` or `ib5.g()`) to the native proxy port (`ib5.f`) when the host is local.

Verified proxy configuration flow:
- The app loads `PreLoad` from `/Ca8d5/init/PreLoad`.
- `PreLoad.Envs` is used by `Interfaces.initenv()`.
- `PreLoad.ns` is used by `Interfaces.initns()` when its length is greater than 6.
- `PreLoad` also contains `EnableProxyForIR` and `EnableProxyForNonIR` fields.
- Issued hosts are stored in SharedPreferences under `proxy_issued_hosts` and restored through `Interfaces.noteIssuedHost()`.
- Routing state can be checked with `Interfaces.hasRoutingConfig()`.

Verified image/media URL patterns:
- Images: `http://127.0.0.1:<port>/Ca8dA/images300/<id>.jpg`
- Backdrops: `http://127.0.0.1:<port>/Ca8dA/images1500/<id>_bg.jpg`
- Media: `http://127.0.0.1:<port>/<urn>`
- API: `http://127.0.0.1:<port>/Ca8d5/...`

The native proxy therefore acts as a local gateway. The app does not call the upstream host directly in normal operation. The upstream host, routing table, and handshake are handled inside `libexo.so`.

## 3. Whether its functionality can be integrated into Nexa

Conclusion: Not safely or reliably.

Reasons:
1. The proxy is proprietary native code with no visible license or SDK terms in the APK.
2. The JNI surface is large and package-specific. It expects classes such as `com.oskolkhan.app.services.Interfaces` and related native registration. Reusing it would require reproducing a large JNI contract and application lifecycle.
3. The native library includes device compatibility checks (`cj4`) that can disable `libexo` on a device and store compatibility state. This makes behavior device-dependent.
4. The native proxy uses DoH, routing tables, issued hosts, and proxy tokens that are not documented outside the binary.
5. Only ARM ABIs are present. x86 Android TV emulator images and some TV devices would have no native binary.
6. The proxy's real upstream target is not present as a readable constant. It is configured through native state and server responses.
7. Integrating a third-party native proxy into a renamed app with a different package name creates legal and maintenance risk.

Nexa therefore keeps a direct HTTP transport in the OskolKhan adapter. It does not load `libexo.so`, does not start the native proxy, and does not send a fabricated `x-oskol-pt` value.

## 4. Required native dependencies if someone still tries integration

For reference only:
- `libexo.so` for `arm64-v8a` and/or `armeabi-v7a`.
- `libc++_shared.so`.
- Standard Android system libraries: `libz.so`, `libdl.so`, `libandroid.so`, `libc.so`, `libm.so`.
- JNI classes matching the native method names.
- Application lifecycle integration for proxy start, stop, issued-host restore, and device compatibility state.
- DoH bootstrap addresses used by the original app: `1.1.1.1`, `8.8.8.8`, `178.22.122.100`.

This is not recommended and is not implemented in Nexa.

## 5. Changes implemented in this phase

- Added `analysis/OSKOLKHAN_NATIVE_PROXY.md` with the findings above.
- Added `app/src/main/java/com/delfan/tv/data/oskolkhan/OskolKhanNativeProxy.kt`.
  - Documents the verified local proxy constants.
  - Provides pure helpers for validating a proxy port and building the verified local proxy base URL and media base URL.
  - Exposes `isIntegrated = false`.
  - Provides an `OskolKhanProxyLifecycle` class whose `start()` always fails with a clear blocker. Its state remains `UNAVAILABLE`.
- Updated `OskolKhanProtocol` and `OskolKhanApiClient` documentation to state that direct HTTP is used and the native proxy is not integrated.
- Added `app/src/test/java/com/delfan/tv/data/oskolkhan/OskolKhanNativeProxyTest.kt`.
  - Tests port validation.
  - Tests verified local proxy URL construction.
  - Tests that lifecycle start is unavailable and does not report running.
- Updated the OskolKhan adapter documentation to point to this report.

No Delfan network code was changed.

## 6. Build and test results

Commands used:

```sh
export JAVA_HOME=/tmp/scratchpad/jdk17
export ANDROID_HOME=/tmp/scratchpad/sdk
export ANDROID_SDK_ROOT=/tmp/scratchpad/sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH
./gradlew testDebugUnitTest --console=plain
```

Result: `./gradlew testDebugUnitTest` completed successfully: 290 tests, 0 failures, 3 skipped (the 3 live TVDB tests gated by `TVDB_LIVE_TEST`). A pre-existing flaky `ImageCompatibilityTest.imageRequestCancellationIsReportedWithoutHanging` failed once in an earlier full run and passed on rerun; it is unrelated to this change.

```sh
TVDB_API_KEY=local-build-verification-placeholder ./gradlew assembleDebug --console=plain
```

Result: `TVDB_API_KEY=local-build-verification-placeholder ./gradlew assembleDebug` completed successfully. APK: `app/build/outputs/apk/debug/app-debug.apk`.

## 7. Remaining blockers to real OskolKhan connectivity

1. The original app's native proxy is not reproduced. Direct HTTP works for catalog, search, guest auth and images, but full playback URL signing (`spike`, issued hosts) is not implemented. `rb.java` shows `spike()` is a native method in `libexo.so`; the issued host is dynamic and includes server `PreLoad` salt data. No public protocol specification exists.
2. The upstream host is verified live: `185.229.134.55` with `Host: instantgame.ir`. Public DNS for `instantgame.ir` is NXDOMAIN.
3. Guest auth, catalog, detail, search and images are live-verified. Authorized paid-session behavior is unverified because no account is available.
4. `PreLoad.Envs` and `PreLoad.ns` are live-observed and decoded, but their native initialization path is not reproduced.
5. `GetFilesV2` returns only YouTube trailers outside Iran for tested titles. Real stream files, range requests and playback behavior are unverified.
6. Subtitle endpoints `/r/` and `/srt/` returned HTTP 504.
7. The native proxy's `x-oskol-pt` handshake is intentionally not fabricated. Direct mode does not need it for the verified endpoints.

## Verification status

- Static APK findings: completed.
- Mock-server tests: completed for protobuf parsing, repository behavior, server switching, guest auth and proxy helper behavior.
- Real-server verification: completed for health, PreLoad, FAQ, home, item, itemdetail, search, getmore, guest auth and images. Full playback not verified.

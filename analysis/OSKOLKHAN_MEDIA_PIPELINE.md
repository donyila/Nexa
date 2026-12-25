# OskolKhan real media URL and playback pipeline

Date: 2026-12-25
Reference APK: `original-apk/OskolKhan.apk` (package `com.oskolkhan.app`, unchanged)
Nexa branch: `freebuff/8a79746ad174832199c90074`
Status: route-table, urn routing and pinned-TLS playback implemented and live-verified at transport level; real-device end-to-end playback with a Google session is not yet verified.

## 0. Handling of the supplied link

The user supplied one real link that the original OskolKhan app produced for an authorized episode. It is treated as sensitive, temporary playback/download authorization.

- The link is not in this report, source code, tests, build files, APK, commit message or logs.
- It was decoded locally only (route selector, CDN path, file name, mirror behaviour, headers, byte ranges). The temporary local copy was deleted.
- The live test reads an urn from an environment variable (`OSKOLKHAN_LIVE_URN`) and is skipped when that variable is not set.
- No signature, token, cookie or URL was created or fabricated. No access, subscription or region rule was bypassed.

## 1. Analysis of the real media link

### 1.1 What the link is

The link is **not a direct CDN media URL**. It is the original app's local-proxy link (the same shape as "open in external player" / "copy link"):

```
http://<60 random [a-z0-9]>.<40 random [a-z0-9]>.<saltDomain>:1221/<spikeA>/<spikeB>/<fileName>
```

Verified pieces:

| Part | Finding |
|---|---|
| Scheme / port | `http` on port `1221`. This is the local proxy port that the native library (`libexo.so`) bound on that device. The real CDN is HTTPS on port 443. |
| Hostname | Two random labels (60 and 40 chars from `[a-z0-9]`) plus `saltDomain`. The host is random on every new link. `saltDomain` is the live `PreLoad` field 17 bytes XOR `0x45`; the live PreLoad value matched the observed suffix. It is a fixed server value, not a user token. |
| `spikeA` | Reverses with the app's `spike` transform using the full host as the key. Result: `/<routeSelector>/<CDN path>/<fileName>`. The route selector is the first urn segment. |
| `spikeB` | Reverses to `PalangOskol` + 200 random chars + `PalangOskol`. It is the local-proxy credential between the Java player and the native proxy. It is not used for CDN requests. |
| Trailing file name | Display/download name only. It is not sent to the CDN path (the CDN path is inside `spikeA`). |

Base-62 ordering correction: public reverse-engineering notes say `spike` writes base-62 digits least-significant first and note that digit order had no device oracle. The real link from the device decodes correctly only when the last character is the least-significant digit (standard most-significant-first text). Nexa follows the device evidence. Route-selector tokens such as group ids are decoded from the end as standard base-62 too.

### 1.2 Decoded urn and real CDN request

After reversing `spikeA`, the media urn is:

```
<routeGroupId>/<cdnPath>/<fileName>
```

The route group id was resolved against the live server route table (`GET /init/Peak/<MMddHH>X`). Live table decode gave three route endpoints for that media group.

Each endpoint row provides: connect IPv4, host name, SPKI SHA-256 pin, and TLS flag. The real fetch that matched the app's transport was:

```
GET https://<routeHost>/<cdnPath>/<fileName>
connect to <routeIP>:443, SNI = Host = <routeHost>
TLS leaf public key SHA-256 must equal the SPKI pin from the same route row
User-Agent: server PreLoad.Envs template (mobile Chrome UA)
Accept: */*, Accept-Encoding: identity, Range: bytes=...
```

Observed results from this environment:

| Check | Result |
|---|---|
| Mirror 1 | `206 Partial Content`, `Content-Range: bytes 0-1023/283688496`, `Content-Type: application/octet-stream`, 1024 bytes, body starts `1a 45 df a3` (EBML/Matroska header). |
| Mirror 2 | `404 Not Found` (HTML). Failover is required. |
| Mirror 3 | `206 Partial Content`, same size and body prefix. |
| `HEAD` on mirror 1 | `200 OK`, `Content-Length: 283688496`, `Accept-Ranges: bytes`. |
| Direct request to the link host | Not usable outside the device. It is the device's own proxy address; no CDN host is contacted by that host/port pair. |
| Plain CA-validating HTTPS | Fails: the CDN certificate expired on 14 Sep 2025 and its CN does not match the route host. This matches the original app, which uses pin-only TLS from the route table. |
| Wrong SPKI pin | Connection rejected (`public key does not match pinned public key`). |
| Cookies / Authorization / Referer | None were needed or sent. Responses had no `Set-Cookie`. |
| Response body | Plain MKV bytes. No extra request signing, no transport encryption wrapper on the body, no token in the path. |
| Time limit | The path contains no token, timestamp or signature. The server sends `Expires`/`Cache-Control: max-age=1800` for CDN caching, not an access expiry. This does not prove the path is permanent; treat every link as temporary. |
| Mobile UA | Sent as in the reference app and from `PreLoad.Envs`. The CDN may gate on it; it is not proven optional. |

### 1.3 Does it need a proxy?

The original app needs its local proxy because the link is a proxy URL that hides the urn and uses the proxy's own port. The CDN itself needs no proxy: given the urn, Nexa can fetch from the route endpoints directly with a pinned TLS GET and Range. Nexa does this with a Media3 `DataSource` and a custom pin-checking `X509TrustManager`. It does not load `libexo.so`, does not open a local proxy port, and does not reuse `spike`/`PalangOskol` for upstream traffic.

## 2. Original pipeline vs Nexa

Observed original pipeline:

```
authorized account session (Google etc.)
  -> catalog / item / GetFilesV2 returns FileV2 entries: urn = <routeSelector>/<cdnPath>/<file>
  -> player chooses FileV2
  -> in-app: 127.0.0.1:<proxyPort>/<urn>
     external link: http://<random>.<salt>:<proxyPort>/<spike("/"+urn, host)>/<spike(PalangOskol...)>/<name>
  -> native proxy: decode route groups from urn's first segment
  -> /init/Peak route table: group -> endpoints (IP, host, SPKI pin, TLS)
  -> pinned TLS Range GET https://<host>/<cdnPath> (SNI = Host)
  -> fail over across mirrors -> pipe bytes to player
```

Where Nexa diverged before this change:

1. **File decoding**: `OkGroup` read tag 1 as a title string. Live `GetFilesV2` responses put a numeric id in tag 1 (wire type 0). Parsing a real response could fail or lose the tree. Fixed with wire-type-aware decoding. `OkFile.isDub` used tag 17; the APK model uses tag 16. Added `color` (tag 10) and `vurn` (tag 15).
2. **Playback URL**: Nexa built `http://185.229.134.55/<full urn>`. That sends the route selector to the API IP over plain HTTP. It is not a valid media fetch. Now Nexa stores the urn in a local `oskolkhan://` Media3 URI; the OskolKhan data source resolves it at open time.
3. **Transport**: Nexa used ordinary HTTP without route endpoints or pins. Now it fetches the route table from `/init/Peak/<MMddHH>X`, selects endpoints per media group, connects to the route IP with SNI/Host = route host, requires the route SPKI pin, sends Range, and fails over on 404/5xx/IO errors. Delfan URLs and trailers still use the previous default data source.
4. **Why guest still sees only trailers**: live `GetFilesV2` without an authorized account (and with guest `id`/`carry`, `GetFilesV1`/`V2`, query and form attempts) returns only the social trailer group: YouTube URLs, `FileV2.social = true`, no real media urn. The original app returned real files for the user's authorized Google account. Nexa does not bypass this; the real urn used for verification came from the user's authorized link. The Google sign-in flow is implemented (v1.4.1); whether `GetFilesV2` then returns real files must be checked on a real device. If it does not, the next evidence to collect is the device response (`birth`, `contentType`, `Vip`, `VipLevel`) and any `SetBirth`/`SetContentTypes` follow-up; no invented values will be sent.
5. **No upstream session token**: no token header, cookie or query signature for media was found in the APK Java layer or on the live CDN. Nexa sends none. It does not invent session headers.

## 3. Implementation in Nexa (v1.4.2)

- `OskolKhanMediaRouting.kt`
  - `OskolKhanSpike`: custom alphabet, base-62 encode/decode, `spike`/`unspike`, urn route parser, local-link decoder (for diagnostics/tests).
  - Rejects external URLs, missing selectors, empty paths and `..`.
- `OskolKhanRouteTable.kt`
  - Decodes `interfacess` (`key`, groups, endpoints, `HsN` hosts, `Cpis` SPKI pins, XOR with key).
  - Drops TLS endpoints without a pin. Never falls back to unpinned TLS.
- `OskolKhanMediaDataSource.kt`
  - `OskolKhanMediaRouteStore`: fetches/caches `/init/Peak/<MMddHH>X` and the PreLoad mobile UA; maps urn route ids to endpoints.
  - `OskolKhanPinnedTls`: connects to the route IP, SNI/Host = route host, verifies SHA-256 of the leaf SPKI against the route pin, no redirects, no unpinned TLS path.
  - `OskolKhanMediaDataSource`: Media3 `DataSource`; sends Range, handles 206 and 200-with-skip, tries all mirrors, streams bytes to ExoPlayer.
  - `OskolKhanAwareDataSourceFactory`: sends `oskolkhan://` URIs to the pinned source; leaves every other URL on the existing default HTTP source.
- `OskolKhanApiClient.peak(seed)` fetches the route table.
- `OskolKhanStreamResolver` and `OskolKhanRepository` return the local playback URI for valid media urns and reject trailer-only or unroutable entries.
- `ServerManager` / `AppContainer` / `PlayerScreen`: wire the aware factory into the existing ExoPlayer; Delfan keeps the same `DefaultHttpDataSource` timeouts and redirects.

Security notes:

- The CDN certificate is expired. CA verification cannot succeed. The official app's protocol is public-key pinning from the server route table. Nexa replaces CA/hostname validation with the strict SPKI pin check; it does not use a trust-all manager, does not ignore a missing pin and does not allow redirects.
- The route table itself is fetched over the existing OskolKhan API transport. The app's `settings.insecureLoginAllowed` gate for login remains unchanged.
- No URL, urn, token or pin from the user's link is embedded in source, tests or the APK. No new logging of media URLs was added. API client logs keep redacted URLs.

## 4. Independent reference review

`sina-salahshour/oskolkhan-desktop` is public on GitHub with `UNLICENSED` / "Private — not for redistribution". Only its public documentation was read as a research lead; no code was copied or redistributed.

Useful documented findings confirmed against the APK and live server:

- Native protocol uses an `/init/Peak/<MMddHH>X` route table with group ids, IP/host/SPKI rows, XOR-obfuscated hosts/pins.
- Upstream request is plain HTTPS with SNI = Host = route host, pinned SPKI, mobile UA, Range, no token or signing.
- In-app media is fetched by removing the urn's first (base-62 route id) segment and sending the rest to the CDN host.
- The `/stream` reverse proxy in that project is its own local loopback server; it is not a backend endpoint. Nexa does not need it because Media3 can use a custom data source directly.

Difference found from the real device link: the desktop notes assumed `spike` writes base-62 digits least-significant first. The real link decodes only with the opposite order. Nexa uses the device-verified order. The route-id decoding (from the end) matches both.

## 5. Tests and live verification

New tests:

- `OskolKhanMediaRoutingTest` (12): spike vector and round trip, route-id decode, urn parsing and rejection rules, playback URI round trip, local-link decode, route table decode (XOR hosts/pins, invalid pin row rejected, negative group id), SPKI pin match/mismatch, live-shaped FileV2 tree decode, verified FileV2 tags (season, episode, size, color, vurn, isDub tag 16, social), PreLoad salt decode, peak seed.
- `OskolKhanMediaDataSourceTest` (5): mirror failover with Range forwarded, seek Range, 200-with-skip, all mirrors failing, missing route.
- `OskolKhanLiveMediaTest` (2, skipped unless env vars are set): decodes a local link supplied in `OSKOLKHAN_LIVE_LOCAL_URL`; fetches a real urn supplied in `OSKOLKHAN_LIVE_URN` through the live route table and pinned TLS data source and checks the Matroska header.

Results:

- Focused unit/UI suite (all OskolKhan tests, Google/Guest login UI, Delfan protocol/resolver tests, ServerManager): **70 tests, 0 failures, 0 errors, 2 skipped** (the live tests without env vars).
- Live run with the user's link and its decoded urn in environment variables: **2 tests, 0 failures, 0 skipped**. This covers the route table request, endpoint selection, SPKI-pinned TLS connection, Range GET, 1 KiB read with EBML magic, and local-link decode. The link is not stored in the test or report.
- Full file playback to the end on an Android TV device was **not** tested in this environment.
- Real Google-login `GetFilesV2` and end-to-end on-device playback are **not** verified. They need the Google-console registration and the user's TV device.

Device/follow-up checklist:

1. Install the new APK on the Android TV device with the registered signing key and Google account.
2. Sign in with Google; confirm `/init/GCredentialAuth` returns an authorized session.
3. Open a title that the original app can play; check `GetFilesV2` returns non-social FileV2 entries with route-selector urns. If it still returns only trailers, capture `birth`, `contentType`, `Vip`, `VipLevel` and the response fields before any follow-up endpoint is added.
4. Select an episode; confirm ExoPlayer shows the MKV and seek works (Range requests). Check logs have no media URLs.
5. Confirm Delfan playback and trailers still use the default HTTP data source and behave as before.

## 6. Deliverable

- Debug APK: `release/v1.4.2/Nexa-v1.4.2-debug.apk`
- Package: `com.nexa.tv`, version 1.4.2 (versionCode 24), minSdk 23, targetSdk 34
- Size: 28,577,399 bytes
- SHA-256: `9f2f7896ef1e3d2da415bedeb513f1e32ea6d0d0df55dea75c8b942c16d6380d`
- Signer certificate SHA-256: `c9be214d5b734f0f2e697cd0a1d9414e69b35551045408371658caa6ee0665db`
- Signer certificate SHA-1: `f5edce1d67d3c30915a8f87aac5bf2726ffdb67f` (same debug keystore as v1.4.1; must be registered for the Google web client ID)
- Built with: `assembleDebug` (TVDB_API_KEY placeholder for build verification only)
- The APK was checked for the supplied link's host token and file name patterns: none present.
- `original-apk/OskolKhan.apk` is unchanged. Delfan code paths and the default HTTP data source are preserved.

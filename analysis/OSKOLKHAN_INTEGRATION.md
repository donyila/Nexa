# OskolKhan APK analysis and integration notes

Reference file: `original-apk/OskolKhan.apk` (not modified). Tools used: JADX 1.5.1, `aapt2` from Android build-tools 35.0.0, APK zip inspection.

This document separates **verified APK facts** from **assumptions / unverified behavior**. No live OskolKhan server or account was available during implementation, so live server compatibility is **not verified**.

## 1. Reference APK facts (verified)

- Package: `com.oskolkhan.app`, versionName `2.0.46`, versionCode `86`.
- minSdk `24`, targetSdk `36`.
- TV launcher activity: `com.oskolkhan.app.ui.Activities.splash` with `LEANBACK_LAUNCHER`.
- Written in Kotlin/Java; uses Retrofit for HTTP, Square Wire (`squareup.wire`) generated protobuf models, ExoPlayer/Media3 classes, and native libraries including `libexo.so`.
- Retrofit base URL is built at runtime as `http://127.0.0.1:<port>/` (a local native proxy). The app starts this proxy through native code (`Interfaces.initenv`, `initns`, `spike` were observed). The proxy process adds a generated random `x-oskol-pt` header and handles DNS-over-HTTPS / obfuscated routing configuration inside native code.
- Because the real upstream host and proxy handshake are hidden in native code, the dex files do **not** contain a readable upstream base URL.
- Cleartext network security config lists `instantgame.ir` as an allowed cleartext domain. This is the only host hint in resources; it is **not proof** that the production API is served directly from that host.
- Image and media URLs observed in code use the same local proxy base with the path prefix `/Ca8dA`:
  - poster: `base + "/Ca8dA/images300" + img + ".jpg"` (APK `img` values normally start with `/`)
  - backdrop: `base + "/Ca8dA/images1500/" + img_without_leading_slash + "_bg.jpg"`
  - stream: `base + "/" + file.urn` (sometimes `vurn`)

### Verified API endpoints (Retrofit interfaces)

All paths are under the proxy base. Requests use GET for data endpoints and form-urlencoded POST for auth/operator endpoints unless noted.

| Method | Path | Verified form fields / notes |
|---|---|---|
| GET | `/Ca8d5/init/PreLoad` | Preload configuration (genres, labels, env values). |
| POST | `/Ca8d5/init/tauth` | `DeviceId`, `DeviceName`, `Model`, `AndroidVersion`, `FCM` |
| POST | `/Ca8d5/init/eauth` | `UserName`, `Password`, `DeviceId`, `DeviceName`, `Model`, `AndroidVersion`, `FCM` |
| POST | `/Ca8d5/init/gauth` | `Token` + device fields |
| POST | `/Ca8d5/init/GCredentialAuth` | `Token` + device fields |
| POST | `/Ca8d5/init/Auth` | `id`, `carry`, `DeviceId` (session refresh) |
| POST | `/Ca8d5/init/logout` | `DeviceId` |
| GET | `/Ca8d5/data/home/{page}` | Home sections + titles. |
| GET | `/Ca8d5/data/item/{id}` | Title summary. |
| GET | `/Ca8d5/data/itemdetail/{id}` | Extended detail, people, recommendations, trailer. |
| POST | `/Ca8d5/data/getmore/{endpoint}/{page}` | `_plh=834729` form constant; pagination for a section endpoint. |
| POST | `/Ca8d5/operator/Search` | `Phrase`, `Type`, `IgnoreTypes`, `Page`, `_plh=834729`. |
| POST | `/Ca8d5/operator/like` | `category`, `item`, `on`, `status` |
| POST | `/Ca8d5/operator/watch` | `fid`, `tid`, `length`, `last`, `on` |
| POST | `/Ca8d5/operator/SyncStuff` | Sync endpoint; payload not fully decoded. |
| POST | `/Ca8d5/operator/SyncStatistics` | Sync endpoint; payload not fully decoded. |
| GET | `/Ca8d5/UserStuff/GetFilesV2/{id}` | Nested group/file protobuf (`FileV2`) with playback streams. |
| GET | `/Ca8d5/UserStuff/GetTracks/{id}` | Subtitle/audio track protobuf (`Track`). |
| GET | `/Ca8d5/srt/{Path}` | Subtitle file proxy path. |
| GET | `/Ca8d5/r/{I}` | Reference route, purpose not fully verified. |
| GET | `/Ca8d5/Test/Hi` | Health/test endpoint. |

### Verified protobuf fields (Wire tags used by `OskolKhanModels.kt`)

- `OAuth` (auth response): `1 status`, `2 birth`, `3 contenttype`, `4 id`, `5 plan`, `6 carry`, `7 Name`, `8 Family`, `11 Age`, `12 Vip`, `13 VipLevel` (also `9`, `10` booleans).
- `GenericTitle` (home/list/search item): `1 id` (varint), `2` Persian title, `3` English titles (repeated), `4` year, `5` contentType (`2` = series), `6` genre ids (repeated), `7` country ids (repeated), `8` rank (float), `9` votes, `10` img path, `11` content rating, `12` must-see, `13`/`14`/`15`/`16` score fields, `17` description, `20` key/value tags, `22` isDub, `23` season, `24` episode, `25` quality, `26` original titles (repeated).
- `Home`: `1` repeated section, `2` hasMore. Section: `1 id`, `2 title`, `3 type`, `4 hasMore`, `5 moreEndpoint`, `6` repeated item.
- `GetMore`: `1` repeated item, `2` hasMore, `3` total.
- `TitleDetail`: `5` runtime, `10` people (`11` recommended, `12` comment, `18` trailer and other fields present in model).
- `FilesV2`: `1` root group, `2` downloadable, `4` banner. Group: `1` titles, `2` child groups, `3` files, `10` id, `20` season. File: `1 id`, `2 urn`, `3 description`, `4` adaptive, `7` downloadable, `8` season, `9` episode, `11` titles, `12` size, `13` extra info, `17` isDub.
- `Track`: `1 id`, `2 file id`, `3 type`, `4 lang id`, `6 title`, `8 urn`, `9 delay`, `15` time length, `19` season, `20` episode.
- `PreLoad`: revision, repeated genre/status/rating/country/language label lists, env, bot URL, ns, guest-login flag (decoded in `OkPreload`).

## 2. What Nexa implements for OskolKhan

Implemented from the verified endpoints and protobuf fields:

- `OskolKhanProtocol`: paths, `_plh` value, base URL normalization, verified image/backdrop/media URL builders.
- `ProtoWire` + `OskolKhanModels`: minimal protobuf reader and decoders for the messages above. Unknown fields are skipped.
- `OskolKhanApiClient`: form POST + GET requests, preload cache, OAuth/data/UserStuff/operator calls, cache reset on endpoint change.
- `OskolKhanAuthRepository`: independent session store; login through `/init/eauth`; restore from encrypted storage; refresh through `/init/Auth`; logout clears only the OskolKhan store and sends best-effort `/init/logout`.
- `OskolKhanRepository` (implements the same `DelfanRepository` normalization boundary as Delfan): home rows, movies/series first page, section "get more" pagination, search, details with seasons/episodes/streams, related titles, cast and people.
- `OskolKhanStreamResolver`: resolves the selected episode/file through `/UserStuff/GetFilesV2/{id}` and builds `base + "/" + urn`; Media3 playback is shared with Delfan.
- Honest unsupported results: collections, favourites mutation/local server sync, genre filter pages (only preload genre labels are listed; ids are assumed 1-based), cast works and news return empty/failure instead of fake data.

## 3. Assumptions and unverified behavior

1. **Default base URL `http://instantgame.ir/`** is inferred from the reference APK's cleartext network config. It is editable in Nexa's Servers screen. The real upstream may require the native proxy, a dynamically generated `x-oskol-pt` header, routing token, or another host.
2. **Direct requests without the native proxy** are unverified. Implemented requests use plain OkHttp with form fields only; no `x-oskol-pt` header is sent (the APK generator could not be reproduced reliably without live traffic; the token is random per app launch).
3. **Session semantics**: subsequent data calls appear to rely on the stored `carry` token/server-side session; whether an `Authorization` header or cookie is also required is unverified.
4. **Subscription/access rules**: `Vip`, `VipLevel` and `plan` are decoded and displayed as account status. Server-side playback enforcement and error codes are unverified. Nexa does not bypass restrictions.
5. **Content type values** other than `2` (series) are treated as movies based on the reference logic inspected; edge cases are unverified.
6. **Genre/country ids** are numeric in protobuf; their name mapping was not verified against live preload data, so genre pages are not implemented.
7. **Subtitles**: `GetTracks` is decoded and exposed in the details model, but subtitle track URLs are not yet wired into the shared Media3 player for OskolKhan. The `/srt/{Path}` route is documented but not used in Nexa yet.
8. **Registration, guest login (`tauth`/`gauth`/`GCredentialAuth`)** endpoints are present in the API client, but the login UI only uses `eauth`; registration reports "not verified".
9. **Image/stream hotlinking** may fail if the real server expects proxy headers or signed URLs.

## 4. Blockers and required evidence to finish live integration

To verify and finish real OskolKhan playback and account features, the following is needed:

- A reachable API base URL (or how to launch the native proxy / required headers), plus confirmation that direct HTTP requests are accepted.
- A test account (never committed) or a staging environment to verify login, session refresh, expiration messages and VIP restrictions.
- Confirmation of the request/response for data endpoints with the stored `carry` session (header/cookie/parameter), and the exact meaning of `sync`, `like`, `watch` payloads if server-side sync is required.
- A sample title id with files/tracks to verify `GetFilesV2`, `/srt`, subtitle/audio track mapping and Media3 playback.

Until these are available, OskolKhan support is **built and unit-tested against a local mock server that uses the verified paths/payloads**, but **not verified against the real OskolKhan service**.

## 5. Multi-server architecture summary

- `ServerType` (`DELFAN`, `OSKOLKHAN`) and `MediaServerAdapter` (`server/ServerManager.kt`) hold one server's settings, auth, remote/sample catalogue, stream resolver and config actions.
- `ServerManager` creates both adapters, persists the active server in `nexa_servers`, restores sessions in IO, and provides `adapterFor`, `active`, `setActive`, `logout(type)`, `updateConfig(type, url)`.
- Delfan adapter reuses the original `delfan_tv_prefs` and `delfan_secure_session` files so existing installs keep their data.
- OskolKhan uses `nexa_oskolkhan_prefs`, `oskolkhan_secure_session` and `oskolkhan_remote_cache`; `nexa_servers` also stores its base URL override.
- `AppContainer` exposes dynamic `settings`/`auth`/`catalogFor`/`streamsFor` for the active server. `DelfanApp` keys the navigation tree by active server so switching resets screens and recomposes with the new server's settings.
- `ServersScreen` lets the user switch server, view the current address and login state, log out of one server independently, and edit/reset each server's URL with the D-pad and on-screen keyboard.
- Shared Media3 player and normalized `MediaItem`/`Season`/`Episode`/`StreamOption` models remain unchanged; server differences stay inside the adapters and stream resolvers.

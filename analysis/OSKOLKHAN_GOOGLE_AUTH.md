# OskolKhan Google authentication — technical report

Date: 2026-12-25. Branch: `freebuff/8a79746ad174832199c90074`.
Reference APK: `original-apk/OskolKhan.apk` (package `com.oskolkhan.app`, version 2.0.46, versionCode 86; not modified).

This report records the Google sign-in flow observed in the original APK and the matching implementation added to Nexa. No real Google account credentials were used in this environment. No authenticated playback success is claimed.

## 1. Observed Google sign-in flow in the original APK

Sources: JADX decompilation at `/tmp/oksrc/sources`, resources at `/tmp/oksrc/resources`, and live probes of the direct API.

### 1.1 SDKs and configuration

- `AuthActivity` uses Google Credential Manager (`androidx.credentials`, version 1.6.0) with the Google ID helper library (`com.google.android.libraries.identity.googleid`, version 1.2.1 in the APK) and also keeps a legacy `GoogleSignIn` client.
- The Google ID option is built as:

```java
new GetGoogleIdOption.Builder()
    .setFilterByAuthorizedAccounts(false)
    .setServerClientId(getString(R.string.default_web_client_id))
    .setAutoSelectEnabled(false)
    .build();
```

- `default_web_client_id` in `res/values/strings.xml` is the public OAuth web client ID:

```text
853070906281-662g6ir7rfn38p0lddgq22idjn6tuse9.apps.googleusercontent.com
```

- No OAuth client secret, redirect URI, or password is used in this flow. Google Play services returns a signed Google ID token for the selected Google account.

### 1.2 Credential Manager flow (current button)

1. `AuthActivity` registers an activity result launcher (`this.n0 = registerForActivityResult(new l5(3), new un(this, 2))`).
2. The `btn_google` button starts the Credential Manager request.
3. The result reaches `AuthActivity.l(mo2)`:
   - It accepts only `GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL`.
   - It reads the token with `GoogleIdTokenCredential.Companion.createFrom(data).getIdToken()`.
   - On a parse error it shows a local error and sends nothing.
4. `AuthActivity.q(String idToken)` calls the Retrofit method:

```text
POST /Ca8d5/init/GCredentialAuth
Form fields: Token=<Google ID token>, DeviceId, DeviceName, Model, AndroidVersion, FCM
```

5. Through the native proxy the prefix `/Ca8d5` is stripped, so the verified direct upstream path is `POST /init/GCredentialAuth` with the same form fields.

### 1.3 Legacy GoogleSignIn flow (old button)

- `AuthActivity` also creates `GoogleSignIn.getClient(..., requestEmail().requestIdToken(default_web_client_id))`.
- The old button (`btn_googleold`) returns a `GoogleSignInAccount`; `AuthActivity.m(Task)` reads `getIdToken()` and calls:

```text
POST /Ca8d5/init/gauth
Form fields: Token=<Google ID token>, DeviceId, DeviceName, Model, AndroidVersion, FCM
```

- Both endpoints return the same protobuf `PModel.OAuth` message. Nexa uses `/init/GCredentialAuth` for the Credential Manager flow.

### 1.4 OAuth response, persistence and follow-up steps

- `PModel.OAuth` protobuf fields: `1 status`, `2 birth`, `3 contentType`, `4 id`, `5 plan`, `6 carry`, `7 Name`, `8 Family`, `9 IsGetter`, `10 IsWatcher`, `11 Age`, `12 Vip`, `13 VipLevel`.
- On a valid Google token the server is expected to return `status=1` and a non-empty `carry` (the OskolKhan session). A live probe with an invalid token (`Token=not-a-real-google-token`) returned HTTP 200 with an empty body. Nexa treats an empty or `status=0` response as rejected.
- `AuthActivity.j()` persists the OAuth bytes in ObjectBox (`BinKeyValue`, key `AuthInfo`). It stores the OskolKhan OAuth session; it does not store the Google ID token.
- The same method updates Firebase Messaging topics for the returned `contentType` and later passes `id`, `contentType` and `plan` to the native proxy through `Interfaces.postInit(id, contentType, plan, 86)`. `Interfaces` also receives `setVIP` and `setVIPlevel`.
- `AuthActivity.i()` shows extra setup steps when the OAuth response has `birth=false` or `contentType=0`. The APK contains `POST /Ca8d5/init/SetBirth`, `GET`/`POST /Ca8d5/init/GetContentTypes`, and `POST /Ca8d5/init/SetContentTypes` for these steps. Nexa does not invent birth or content-type values; the real account response must be observed on device first.
- The Google ID token is therefore not an OskolKhan access token. It is only an input to `/init/GCredentialAuth`. The OskolKhan access session is the returned `carry`.

### 1.5 How authenticated requests differ from guest requests

Static findings:

- The Retrofit interfaces (`dk`, `tj7`) put no `Authorization` header on requests and add no token interceptor in Java. `carry` and `id` appear only as form fields on auth-related methods (`/init/Auth`, `/init/SetBirth`, `/init/SetContentTypes`, `/init/GetContentTypes`).
- `GET /UserStuff/GetFilesV2/{id}` and `GET /UserStuff/GetFilesV1/{id}` take only the path id.
- The original app sends API and media traffic through the local native proxy (`http://127.0.0.1:<port>/Ca8d5/...`). `libexo.so` receives the VIP flags and `postInit(id, contentType, plan, 86)`. The native session/routing behavior is not documented.
- Live probes with the public guest session (`carry=HA0YDR0=`, `id=1`) did not change `GetFilesV2` or `GetFilesV1`: they still returned only `Social=1` YouTube trailer entries. Sending `carry`, `id`, `token` or `Authorization` in query or headers made no difference from this environment.
- HTTP response headers showed `x-hash-i` and `x-xash-i`, but no decompiled Java code reads them and no request field is documented for them. Nexa does not fabricate them.

Consequences for Nexa:

- Nexa's direct client matches the verified Java request shape. It stores the OskolKhan `carry` in the isolated encrypted store and sends it only where the verified protocol puts it (session refresh and follow-up auth forms as implemented).
- Whether the server binds the Google session to the device/IP, a session cookie, or native proxy state must be checked on a real device. If a real response shows a required cookie or header, it must be taken from the verified server response, not guessed.

### 1.6 GetFilesV1/V2 and playback authorization after Google login

- Not verifiable without an authorized Google login on a real device. The guest responses were trailer-only.
- The APK has no new Java endpoint that issues playback signatures after login. Playback still starts from the `FileV2` entries (and `GetTracks` for tracks), then the native proxy signs issued-host URLs with `spike` and the server `PreLoad` salt. That `spike` path remains proprietary and unimplemented in Nexa (see `OSKOLKHAN_LIVE_CONNECTIVITY.md` §11.4).

## 2. Implementation in Nexa

Files added or changed:

- `app/src/main/java/com/delfan/tv/data/oskolkhan/OskolKhanGoogleSignIn.kt`
  - Uses Android Credential Manager `GetGoogleIdOption` with `filterByAuthorizedAccounts=false`, `autoSelectEnabled=false` and the configured server client ID.
  - Opens Google's own account selection UI. Nexa never renders or reads a Google password form.
  - Extracts only the Google ID token and returns clear errors for cancel, no account, missing Google Play services, configuration error and invalid response.
  - Logs only the exception class name. It never logs the token, credential, email or account data.
- `app/src/main/java/com/delfan/tv/domain/repository/Repositories.kt`
  - Adds `AuthRepository.supportsGoogleLogin` (default `false`) and `googleLogin(idToken)` (default unavailable). Delfan and sample do not change.
- `app/src/main/java/com/delfan/tv/data/oskolkhan/OskolKhanAuthRepository.kt`
  - `supportsGoogleLogin = true`.
  - `googleLogin(idToken)` validates sample mode, blank token and the HTTP risk flag, then calls `OskolKhanApiClient.credentialAuth(idToken)` = `POST /init/GCredentialAuth` with `Token` and the same device fields as the APK.
  - Persists only the returned OAuth session through the existing `oskolkhan_secure_session` store (`EncryptedSharedPreferences`). The Google ID token is not persisted.
  - Restore and logout reuse the existing isolated OskolKhan session path. Guest login is unchanged.
- `app/src/main/java/com/delfan/tv/ui/screens/LoginScreen.kt`
  - Adds **Sign In with Google** (`google-login-button`) only when `auth.supportsGoogleLogin` and remote mode are active.
  - It does not open the Google UI or send the token over HTTP until the user accepts the HTTP risk.
  - A test-only injectable token provider allows UI tests without calling Google Play services.
- `app/src/main/java/com/delfan/tv/common/UiText.kt`
  - Persian and English texts for the Google button, helper text and all Google errors.
- `app/build.gradle.kts`
  - Adds `androidx.credentials:credentials:1.6.0`, `androidx.credentials:credentials-play-services-auth:1.6.0`, `com.google.android.libraries.identity.googleid:googleid:1.2.0`.
  - Adds public build value `OSKOLKHAN_GOOGLE_WEB_CLIENT_ID`. Default is the verified public web client ID from the original app. Override with Gradle property `oskolkhanGoogleWebClientId`. No client secret is used.
  - Version bumped to 1.4.1 (versionCode 23), applicationId stays `com.nexa.tv`.

## 3. Configuration required for Google Sign-In to work

Credential Manager will not issue a Google ID token for `com.nexa.tv` unless Google knows this Android app for the web client ID used. This cannot be done in source code.

Required on the Google Cloud project that owns the web client ID (`853070906281-...`):

1. An **Android OAuth client ID** with package name `com.nexa.tv`.
2. The signing certificate fingerprint of the APK that will run on the TV device:
   - Debug APK built in this workspace: SHA-1 `F5:ED:CE:1D:67:D3:C3:09:15:A8:F8:7A:AC:5B:F2:72:6F:FD:B6:7F`, SHA-256 `C9:BE:21:4D:5B:73:4F:0F:2E:69:7C:D0:A1:D9:41:4E:69:B3:55:51:04:54:08:37:16:58:CA:A6:EE:06:65:DB`.
   - If you rebuild the APK locally, add the SHA-1 of your own debug keystore instead.
   - For a release build, add the SHA-1 of the release keystore.
3. The OAuth consent screen must allow the test Google account.

Other requirements:

- Google Play services on the Android TV device, and the dedicated Google account added on that device (or selectable through Google's prompt).
- If the operator approves a different web client ID, set the Gradle property `oskolkhanGoogleWebClientId` at build time. The OskolKhan server must accept tokens with that audience; this is not verified.
- If Google shows a "not configured / developer console" error, the package and signing fingerprint are not registered for the web client ID. Nexa shows the configuration error message and sends no token.

No redirect URI is needed for this ID token flow. No client secret is used or accepted in Nexa.

## 4. Tests executed

Command (same environment as earlier builds):

```sh
export JAVA_HOME=/tmp/tools/jdk17 ANDROID_HOME=/tmp/tools/android-sdk ANDROID_SDK_ROOT=/tmp/tools/android-sdk
TVDB_API_KEY=local-build-verification-placeholder ./gradlew testDebugUnitTest \
  --tests 'com.delfan.tv.ui.GoogleLoginUiTest' \
  --tests 'com.delfan.tv.ui.GuestLoginUiTest' \
  --tests 'com.delfan.tv.data.oskolkhan.*' \
  --tests 'com.delfan.tv.data.remote.DelfanProtocolTest' \
  --tests 'com.delfan.tv.data.remote.DelfanRemoteStreamResolverTest' \
  --tests 'com.delfan.tv.server.ServerManagerTest' --console=plain
```

Result: **BUILD SUCCESSFUL**, 51 tests, 0 failures, 0 errors, 0 skipped:

- `OskolKhanGoogleAuthTest`: 5 (token exchange request shape, session persistence without Google token, rejected empty response, blocked HTTP, restore/logout isolation from Delfan, Delfan default does not offer Google login)
- `GoogleLoginUiTest`: 3 (button → token → `/init/GCredentialAuth` → stored session; blocked HTTP never opens Google; cancelled Google sign-in shows clear error and sends nothing)
- `GuestLoginUiTest`: 2
- `OskolKhanProtocolTest`: 8
- `OskolKhanRepositoryMockTest`: 8
- `OskolKhanNativeProxyTest`: 5
- `ServerManagerTest`: 8
- `DelfanProtocolTest`: 7
- `DelfanRemoteStreamResolverTest`: 5

These are mock-server and Robolectric UI tests. They do not prove that Google Play services accepts the `com.nexa.tv` signing setup or that the OskolKhan server accepts a real Google token.

## 5. Real-device checklist (not performed here)

Run with the dedicated Google account on the Android TV device and report each result:

1. Open Nexa → Servers → select OskolKhan → Account → Sign In.
2. Accept the HTTP risk in Settings if the server is still on HTTP, or use a valid HTTPS address.
3. Tap **Sign In with Google**, select the dedicated account in Google's own UI, and confirm that no Google password is requested inside Nexa.
4. Confirm the OskolKhan account name/subscription shown after login, and that `/init/GCredentialAuth` returned `status=1` and a `carry`.
5. Close Nexa completely and reopen it; confirm the session is restored (Account screen still signed in).
6. Compare guest and Google-authenticated results for `/data/home/1`, `/data/item/{id}`, `/data/itemdetail/{id}`, `GetFilesV1/{id}` and `GetFilesV2/{id}`. Record whether non-social file entries now appear.
7. Open a movie and a series episode; report `GetFilesV2` file list, any server-issued metadata, resolved URL and Media3 playback result.
8. Test Sign Out, then confirm OskolKhan is signed out and Delfan remains signed in if it was signed in before.
9. If the OAuth response has `birth=false` or `contentType=0`, record the response fields before any birth/content-type values are added.

Do not claim playback works until step 7 succeeds on the real device.

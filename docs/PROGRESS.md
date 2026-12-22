# Progress Log

Newest entry first. Add one at the end of every work session:
what was done, what's next, and any open questions or decisions.

---

## 2026-12-20 – 12-22: Login decided, wire format, wss:// live
PRs: #40 (M1 merged; it also carried #42 FCM token retry and #43 backend bug list), #47, #48, #49, this one.
Backend: shoutbox-backend #65.

**Done**
- **Login decided:** mobile number + OTP via **Firebase Phone Auth**, India only (+91). Owner finished the Firebase
  console setup (Blaze plan, Phone provider, SMS region policy India only, test numbers, debug + release SHA-1/SHA-256,
  Play Integrity API enabled in Cloud project `shoutbox-ba578`).
- **Wire format v2** written in `docs/api/wire-format.md`: envelope with `requestId`, error codes, `userAuth` /
  `tokenAuth` / `updateFcmToken` / `logout`, `setUsername`, `sendMessage`, `message` push.
- **Decided** open-questions 1, 2, 3 (history from backend, later), 4, 5, 17 (unique, permanent usernames), 18.
- **BB-9 fixed:** Caddy TLS proxy in front of the backend (`shoutboxapp.com`, Let's Encrypt, auto-renewed); release
  `WS_URL` is `wss://shoutboxapp.com/ws`. Verified with openssl/curl and the release build on the emulator.
- BB-3 marked fixed (backend #64, which only reached production with #65's deploy because its own deploy failed).

**Next**
- ~~Backend: BB-6~~ done 2026-12-22 (backend #66, key rotated, old key deleted). Next backend: implement wire-format
  v2 (envelope + login + usernames + messages).
- App: M1.5 toolchain upgrade (needed by the Firebase Auth library), then M2 and M3.
- Owner: change the keystore passwords (M1); answer open-questions 6–16 when channels/blocking come up.

**Notes**
- The old Google Play developer account was closed on 2026-06-21 for inactivity; see the Release section in the roadmap.
- Port 8080 is still public for installed apps on `ws://<ip>:8080/ws`; close it once those are gone (BB-9 follow-up).
- Emulator DNS can break on macOS: start it with `-dns-server 8.8.8.8`.
- A release build can't replace a debug-signed install on the emulator; uninstall first.

## 2026-11-28 (session 2): M1 foundation cleanup
Branch `m1-foundation`, 4 commits on top of `main` (docs, build config, dead code, rework). Not merged yet.

**Done**
- All M1 code items (see ROADMAP). Signing values are now in `local.properties` (untracked).
- Verified: debug + minified release builds pass; `ProtocolTest` passes 6/6.
- Tested on the Pixel_XL_API_35 emulator:
  - Upgrade from the old 1.8 release APK, with existing data and offline: the name was imported, old
    messages kept, no crash, backoff 1s/2s/4s.
  - Fresh debug install against a mock v1 server: registration JSON correct, a shout with quotes and a
    backslash round-trips, rotation doesn't reconnect or duplicate, and a server restart gets a reconnect
    plus re-registration.
- The mock server script (Python `websockets`) was kept only in the session scratchpad. Recreate it if
  needed: it answers `type:token` with `{typeofresponse:"token",nearusers}` and broadcasts `type:chat`.

**Next**
- Owner: review/merge `m1-foundation`, change keystore passwords.
- M1.5 toolchain upgrade (recommended), then M2 once open-questions 1–5 are answered.

**Notes**
- `PushNotificationService` saves FCM data messages to Room, and the WebSocket path also saves incoming
  chats. If the server sends both a WS message and an FCM data push for the same shout while the app is
  open, it will appear twice. This was true before M1 too. Revisit in M7 with server-side message IDs.
- Debug builds are now signed with the standard debug key. To switch an emulator/phone from a
  release-signed install to a debug build, uninstall first. Google Sign-In (M3) will need the debug
  SHA-1 registered in Firebase.
- Emulator `adb input keyevent 66` doesn't trigger Compose's IME Send action; tap the Shout button in tests.

## 2026-11-28 (session 1)
**Done**
- Surveyed the existing app (architecture summary is in `CLAUDE.md`).
- Added the backend spec as `docs/api/backend-spec.md`.
- Listed client-side gaps in `docs/api/open-questions.md` (18 items).
- Wrote `docs/ROADMAP.md` (M1–M7).

**Next**
- Start M1 (foundation cleanup). It needs nothing from the backend.
- Backend owner to answer open-questions 1–5 (wire format, push shape, history, auth, `userId` in inputs) so M2 can start.

**Notes**
- The working tree had uncommitted changes from before this session: `versionCode` 9 / `versionName` 1.8, and the WebSocket URL switched to `ws://10.0.2.2:8080/ws` (emulator localhost). Don't ship a release with that URL. M1's BuildConfig task fixes this properly.

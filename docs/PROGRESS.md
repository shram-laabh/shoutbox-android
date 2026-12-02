# Progress Log

Newest entry first. Add one at the end of every work session:
what was done, what's next, and any open questions or decisions.

---

## 2026-12-02: Mock backend added to the repo
Branch `mock-server` (based on `m1-foundation`).

**Done**
- `tools/mock-server/`: Python v1 mock backend (`mock_server.py`), `smoke_test.py` (two fake clients:
  register, chat echo to sender and others, quotes/backslash, string distance, bad input ignored),
  README, `requirements.txt`. The smoke test passes.
- Rule added to `CLAUDE.md` Conventions: protocol changes must update the mock and its smoke test in the
  same PR. Added an M2 roadmap item to rewrite the mock for v2.

**Next**
- Owner: merge `m1-foundation` first, then this branch.
- Not yet tried against the app on the emulator in this session (the 2026-11-28 mock was, and this one
  sends the same messages).

**Notes**
- The venv lives in `tools/mock-server/.venv` (git-ignored); recreate it with the README setup steps.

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

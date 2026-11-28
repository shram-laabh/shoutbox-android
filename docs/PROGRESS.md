# Progress Log

Newest entry first. Add one at the end of every work session:
what was done, what's next, and any open questions or decisions.

---

## 2026-11-28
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

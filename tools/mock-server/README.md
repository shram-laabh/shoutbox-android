# Mock backend

A small Python WebSocket server that imitates the Shoutbox backend, so the app can be run and
tested on an emulator without the real Go server.

It speaks **the protocol the app currently uses** (today: v1, as defined in
`app/src/main/java/com/shoutboxapp/shoutbox/data/remote/Protocol.kt`). It is a test tool, not a
reference: the real contract is `docs/api/backend-spec.md` and the real server.

## Setup (once)
```sh
cd tools/mock-server
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
```

## Run
```sh
tools/mock-server/.venv/bin/python tools/mock-server/mock_server.py      # listens on :8080
```
Install a debug build on the emulator. It connects to `ws://10.0.2.2:8080/ws` (the emulator's
name for your Mac) by default. Every message in and out is printed to the terminal.
For a physical phone on the same Wi-Fi, set `shoutbox.debug.wsUrl=ws://<your-mac-ip>:8080/ws`
in `local.properties`.

What it does:
- `type:token` (register) → replies `{"typeofresponse":"token","nearusers":N}`
- `type:chat` → sends `{"typeofresponse":"chat",...,"distance":"<km>","nearusers":N}` to every
  registered client, **including the sender** (the app only shows its own shout once it comes back)
- anything else is logged and ignored

Handy checks: stop and restart the server to watch the app reconnect and register again
(`adb logcat | grep -i socket`); run two emulators to see shouts going between users.

## Check the mock itself
```sh
cd tools/mock-server && .venv/bin/python smoke_test.py
```

## Keeping it up to date
**Any PR that changes the wire protocol (`Protocol.kt`, or the app's messages in M2+) must update
`mock_server.py` and `smoke_test.py` in the same PR**, and run the smoke test. When M2 moves the
app to the v2 protocol, rewrite the mock for v2 (requests, responses matched by request id, server
pushes) using the sample payloads in `docs/api/samples/`.

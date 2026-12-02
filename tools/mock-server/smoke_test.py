"""Checks that the mock server speaks the protocol the app expects.

Starts the server on a spare port, connects two fake clients and checks the
replies. Run after any change to mock_server.py:  python smoke_test.py
Exits non-zero on failure.
"""

import asyncio
import json
import sys

from websockets.asyncio.client import connect
from websockets.asyncio.server import serve

import mock_server

PORT = 18080


async def recv_json(ws):
    return json.loads(await asyncio.wait_for(ws.recv(), timeout=2))


async def run():
    async with serve(mock_server.handle, "127.0.0.1", PORT):
        url = f"ws://127.0.0.1:{PORT}/ws"
        async with connect(url) as a, connect(url) as b:
            # Registration (same shape the app sends; see RegisterRequest in Protocol.kt)
            await a.send(json.dumps({"type": "token", "latitude": 28.6139, "longitude": 77.2090, "fcmtoken": "a"}))
            assert await recv_json(a) == {"typeofresponse": "token", "nearusers": 1}

            await b.send(json.dumps({"type": "token", "latitude": 28.7041, "longitude": 77.1025, "fcmtoken": "b"}))
            assert await recv_json(b) == {"typeofresponse": "token", "nearusers": 2}

            # A chat with awkward characters reaches both clients unchanged, sender included
            text = 'say "hi" \\ back'
            await a.send(json.dumps({"type": "chat", "username": "Asha", "latitude": 28.6139,
                                     "longitude": 77.2090, "message": text}))
            to_a, to_b = await recv_json(a), await recv_json(b)
            for m in (to_a, to_b):
                assert m["typeofresponse"] == "chat" and m["username"] == "Asha"
                assert m["message"] == text and m["nearusers"] == 2
                assert isinstance(m["distance"], str)
            assert to_a["distance"] == "0.00"
            assert 10 < float(to_b["distance"]) < 20, to_b["distance"]  # Delhi CP -> north Delhi ~14 km

            # Malformed / unknown messages are ignored and the connection survives
            await a.send("not json")
            await a.send(json.dumps({"type": "weird"}))
            await a.send(json.dumps({"type": "token", "latitude": 0, "longitude": 0, "fcmtoken": "a"}))
            assert (await recv_json(a))["typeofresponse"] == "token"
    print("smoke test passed")


if __name__ == "__main__":
    try:
        asyncio.run(run())
    except AssertionError as e:
        print(f"smoke test FAILED: {e!r}", file=sys.stderr)
        sys.exit(1)

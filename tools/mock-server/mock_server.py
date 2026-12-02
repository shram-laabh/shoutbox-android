"""Mock Shoutbox backend for local testing of the Android app.

Speaks the protocol the app currently uses: v1, see
app/src/main/java/com/shoutboxapp/shoutbox/data/remote/Protocol.kt.
Keep the two in sync: when Protocol.kt changes, change this file in the same PR.

v1 in short:
  client -> {"type":"token","latitude":..,"longitude":..,"fcmtoken":".."}
  server -> {"typeofresponse":"token","nearusers":N}
  client -> {"type":"chat","username":"..","latitude":..,"longitude":..,"message":".."}
  server -> to every connected client, sender included (the app shows its own shout only
            when the server echoes it back):
            {"typeofresponse":"chat","username":"..","message":"..","distance":"1.25","nearusers":N}

Run:  python mock_server.py [--host 0.0.0.0] [--port 8080]
The emulator reaches it at ws://10.0.2.2:8080/ws (the app's debug default).
"""

import argparse
import asyncio
import json
import logging
import math

from websockets.asyncio.server import serve

log = logging.getLogger("mock-server")

# connection -> {"lat": float, "lon": float} once it has registered
clients = {}


def distance_km(a, b):
    """Great-circle distance between two {"lat","lon"} points, in kilometres."""
    lat1, lon1, lat2, lon2 = map(math.radians, (a["lat"], a["lon"], b["lat"], b["lon"]))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lon2 - lon1) / 2) ** 2
    return 2 * 6371 * math.asin(math.sqrt(h))


async def handle(ws):
    log.info("connect %s", ws.remote_address)
    clients[ws] = None
    try:
        async for raw in ws:
            log.info("recv %s", raw)
            try:
                msg = json.loads(raw)
                kind = msg.get("type")
            except (ValueError, AttributeError):
                log.warning("ignoring malformed message")
                continue

            if kind == "token":
                clients[ws] = {"lat": float(msg["latitude"]), "lon": float(msg["longitude"])}
                await send(ws, {"typeofresponse": "token", "nearusers": registered_count()})

            elif kind == "chat":
                sender = {"lat": float(msg["latitude"]), "lon": float(msg["longitude"])}
                for other, loc in list(clients.items()):
                    if loc is None:
                        continue
                    await send(other, {
                        "typeofresponse": "chat",
                        "username": msg["username"],
                        "message": msg["message"],
                        # The real v1 server sends distance as a string; the app accepts both.
                        "distance": f"{distance_km(sender, loc):.2f}",
                        "nearusers": registered_count(),
                    })
            else:
                log.warning("ignoring unknown type %r", kind)
    finally:
        clients.pop(ws, None)
        log.info("disconnect %s", ws.remote_address)


def registered_count():
    return sum(1 for loc in clients.values() if loc is not None)


async def send(ws, payload):
    text = json.dumps(payload)
    log.info("send %s", text)
    try:
        await ws.send(text)
    except Exception as e:  # client went away mid-broadcast
        log.warning("send failed: %s", e)


async def main(host, port):
    async with serve(handle, host, port):
        log.info("mock server listening on ws://%s:%d (any path, e.g. /ws)", host, port)
        await asyncio.get_running_loop().create_future()  # run forever


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=8080)
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s", datefmt="%H:%M:%S")
    try:
        asyncio.run(main(args.host, args.port))
    except KeyboardInterrupt:
        pass

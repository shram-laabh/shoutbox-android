# Scaling notes (not planned work)

Written 2026-12-25 from a discussion with the owner. **Nothing here is scheduled**: first see how the product and the
idea pan out. Come back to this when the dashboard (Grafana "Shoutbox backend") shows the server getting busy.
The numbers are estimates, not measurements; a load test would replace them.

## Today
- One Go process on one server (backend `ARCHITECTURE.md`): every live connection, all users and channels in memory,
  the newest 200 messages per channel in memory (message log), written to SQLite in batches. Caddy in front.
- Closed apps get grouped FCM notifications (open-questions #28).
- Rough guess: fine up to tens of thousands online. 1,000 people is no concern.

## What breaks first, in order (also in ROADMAP "Backend: security and capacity")
1. **Every Nearby message walks every user** in the system, not just the zone (`channelUsers`). Fix: a list of users
   per zone. The first real ceiling.
2. **JSON encoded once per recipient** (`deliver` → `enqueue`). Fix: encode once, send the same bytes.
3. **Reconnect rush after each deploy**: all phones at the same second. Fix: a random 0–10 s delay in the app, fewer
   database writes per login.
4. **Memory per connection**, about 20–40 KB: 100,000 online ≈ 2–4 GB. Fix: a bigger server.
5. **One server is a single point of failure.** Backups first (e.g. Litestream: continuous copies of SQLite to cloud
   storage); this matters before any capacity limit.
6. **A crowded zone** (a campus or stadium in one zone): every message to every phone there. Mostly a product limit
   (a chat with thousands posting is unreadable). Fix: smaller zones where people are dense (defined zones,
   open-questions #21).

## Stage 1: one server, made efficient
Fix 1–3, add backups, and move to a bigger server when CPU or memory runs high (minutes, no code change). This goes a
long way. Before acting, a load test: thousands of fake phones against a test copy of the server, to know the real
limit ("30,000 online at 50 messages a second").

## Stage 2: several servers, sharded by zone (owner's idea)
Almost everything belongs to exactly one zone (messages, channels, mutes, history), so if each zone lives on one
server, servers never relay messages to each other.
- **Routing:** the location arrives only in the first message, after the connection is open, so a plain load balancer
  can't route by it. Preferred: any server accepts the login and, if the zone lives elsewhere, replies "reconnect to
  server B" (a new reply in the contract; the app already reconnects well). Alternatives: a lookup the app asks
  first, or a gateway that reads the first message and forwards the connection.
- **Shared data:** accounts, unique usernames, FCM tokens, reports, account deletion are not per zone: they move to
  one shared database (Postgres). The biggest change of this stage.
- **Moving between zones:** reconnect to the zone's server (a second). "Previous areas" history from the owning server
  or the shared database.
- **Rebalancing:** moving a zone = save its state, reload it on the other server. Rare, planned.
- **Limit:** one zone can't outgrow one server; that is what hot-zone clusters are for.

## Hot zones: a cluster only where needed (owner's idea)
Normal zones stay on one server; a crowded zone gets a cluster of servers joined by NATS (or Redis).
- **One owner per zone** still: it checks each message (send limit, mutes, membership), gives it its id and time,
  keeps and stores it, and publishes it once to the zone's NATS subject. Its state (the 200 kept messages, channels,
  mutes and votes, message order) must have one version.
- **Helper servers** only hold phone connections: they deliver what the owner publishes to their own phones, and
  forward state-changing requests (create channel, mute, vote) to the owner. The expensive part (sending to
  thousands of phones) is spread out; the owner's part is cheap.
- **Pushes** to closed apps: from the owner (or shared out by user later).
- **One design, two settings:** keep `deliver` the only place messages go out to phones, behind a small interface:
  in-process for a normal zone, NATS for a hot one. Making a zone hot is then a setting, not a migration (start
  helpers, owner starts publishing, new connections for the zone go to the helpers), even during an event.
- Alternative considered: every zone on any server, all relayed through a broker. Simpler routing and failover, but
  an extra hop for every message, a new system to run, and per-zone state still needs one owner. Zone sharding with
  hot-zone clusters fits a location-based app better.

## Cheap things that keep these doors open
- Keep the per-zone parts of the backend separate (mostly true today) and `deliver` the one exit to phones.
- The "reconnect to this URL" reply in the contract early: both zone sharding and hot-zone clusters need it, and old
  app versions take months to disappear.
- Watch: users online, CPU, memory, deliveries per second, "phones too slow" (send queue full).

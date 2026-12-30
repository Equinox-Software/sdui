# Running several server instances

The SDUI server is stateless, so you can run as many instances as you like
behind one load balancer (`server/compose.yaml` + `server/Caddyfile` is a
working example: `docker compose up --scale sdui=3`).

## What makes it scale

- **Self-contained tokens.** The client authenticates once and sends the JWT
  with every request; every instance verifies it against the same public key.
  No session state is kept in the server, so any instance can answer any
  request - no sticky sessions needed for normal traffic.
- **Shared business data lives in the backend.** With `BACKEND_HOST` set the
  server is a thin layer over the backend's API; each instance reads and
  writes the same data.
- **Per-instance caches.** Static page bytes, the dynamic response cache
  (256 entries, two generations), the schema validation cache (128 entries),
  the JWT verification and identity caches (512 each), and the per-app backend
  read cache are per process. That is fine - they only make each instance
  faster - and they warm up again after a restart. Any instance can verify any
  token because they share the RSA public key derived from
  `JWT_PRIVATE_KEY`.

## Configuration every instance must share

| Variable | Why |
|---|---|
| `JWT_PRIVATE_KEY` | Tokens minted by one instance must verify on all others |
| `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_KEY_ID` | Part of the token check |
| `AUTH_USERS`, `LICENSES` | Same users and entitlements everywhere |
| `BACKEND_HOST` | Where the shared data lives |

`INSTANCE_ID` (or the container hostname) identifies a replica: it appears in
the `/health` answer and in the `X-SDUI-Instance` response header, so a
request can be traced to the instance that served it.

## Load balancer notes

- Health check: `GET /health` (unauthenticated, cheap, names the instance).
- Keep server-sent events unbuffered: `/events/*` streams live updates
  (Caddy: `flush_interval -1`).
- Rate limits are per instance (they count per process), so N instances allow
  N times the requests; a shared limiter needs a shared store.

## Demo mode caveat

Without `BACKEND_HOST` the server runs the in-memory demo backend: cart,
orders, shifts and the notification streams live inside each process. Use a
single instance (or sticky routing) for that mode - the real backend is what
makes multiple instances share state.

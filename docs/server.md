# Server reference

The `server/` module is a Ktor + CIO service that turns data into SDUI pages
and proxies authentication. It is stateless and can run as several replicas
behind a load balancer. For the overall request flow see
[architecture.md](architecture.md); the wire contract is in
[schema.md](schema.md).

```sh
cd server
./gradlew run                       # dev server on PORT (default 8080)
./gradlew installDist               # build/install/sdui_frontend/bin/sdui_frontend
./gradlew test                      # unit + E2E tests
docker compose up --scale sdui=3    # replicas + Caddy load balancer
```

`server/Dockerfile` builds the distribution and runs it with `PORT=80` for
Vercel (`vercel.json` forwards every path to the service). `Procfile` can be
used by other hosts.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `PORT` | `8080` (`80` in Docker image) | HTTP port. |
| `BACKEND_HOST` | unset | When set, `HttpBackendApi` talks to `https://$BACKEND_HOST` and `/auth/login` proxies to the backend. When unset, the server uses `MockBackendApi` and local mock users. |
| `THEME_FILE` | bundled `theme.json` | Server theme JSON (validated against `schema/sdui-theme.schema.json`). |
| `SDUI_PRETTY_JSON` | unset | `true` pretty-prints JSON responses (debugging only). |
| `INSTANCE_ID` | `$HOSTNAME`, else `sdui-local` | Instance id in logs, `/health` and `X-SDUI-Instance`. |
| `JWT_PRIVATE_KEY` | demo key | Base64 PKCS#8 RSA private key used to sign login tokens; must be shared by all replicas and with the backend. |
| `JWT_ISSUER` | demo issuer | JWT `iss` claim. |
| `JWT_AUDIENCE` | `$JWT_ISSUER/hello` | JWT `aud` claim. |
| `JWT_REALM` | `realmeeee` | Auth realm. |
| `JWT_KEY_ID` | demo kid | `kid` in tokens and JWKS. |
| `AUTH_USERS` | `admin:admin,pos:pos,delivery:delivery,inhouse:inhouse,warehouse:warehouse,user:user` | Local user:password list (only used without `BACKEND_HOST`). |
| `LICENSES` | all modules for every demo user | `user:module1,module2;user2:...`; when set, unlisted users get no modules (fail closed). |
| `AUTH_RATE_LIMIT_PER_MIN` | `20` | Login attempts per IP per minute, per instance. |
| `ZIPKIN_URL` | unset | Enables Zipkin span export (e.g. `http://zipkin:9411`). |
| `SDUI_SERVICE_NAME` | `sdui-server` | Zipkin service name. |
| `SDUI_CACHE_<APP>_BACKEND_SECONDS` | per app (below) | Overrides `AppCaches` backend read TTL for an app id, e.g. `SDUI_CACHE_POSAPP_BACKEND_SECONDS=2`. |
| `SDUI_CACHE_<APP>_CLIENT_SECONDS` | per app (below) | Overrides the `cacheSeconds` sent to clients for an app. |
| `SDUI_UPDATE_SNAPSHOTS` | test only | `true` regenerates protocol snapshots. |

### App cache policies (`AppCaches`)

The app id is the module name plus `app` (`pos` → `posapp`).

| App id | Backend read TTL | Client page TTL |
| --- | --- | --- |
| `posapp` | 2 s | 60 s |
| `deliveryapp` | 3 s | 120 s |
| `inhouseapp` | 3 s | 60 s |
| `warehouseapp` | 2 s | 60 s |
| `revenueapp`, `customersapp`, `inventoryapp`, `productionapp`, `purchasingapp`, `serviceapp` | 5 s | 120 s |
| `contractapp` | 0 s | 300 s |
| `infoapp` | 3 s | 60 s |
| `notificationsapp`, `imagesapp`, `capabilitiesapp`, `galleryapp`, `bapp` | 0 s | 0 s |
| `default` (index/playground/demo) | 0 s | 0 s |

`CachedBackendApi` only caches reference data (`products`, `suppliers`,
`employees`, `boxTypes`, `shippingProviders`). Cart, stock, orders, tickets,
inventory movements and every other mutable read/write always goes to the
backend.

## Common HTTP behavior

- **Request headers**: `Authorization: Bearer <jwt>`, `Accept-Language: en|de`
  (first language tag wins, English fallback), `X-SDUI-Client-Version: 3`,
  `X-SDUI-Viewport: compact|medium|expanded`, optional `X-Request-Id` (1..64
  chars; otherwise a UUID is generated), `X-B3-*` trace headers.
- **Response headers**: `X-Request-Id` (always), `X-SDUI-Instance`,
  `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`,
  `Referrer-Policy: no-referrer`, plus `Content-Encoding: gzip|deflate` when
  the client accepts it and the body is ≥ 1 KB.
- **Errors** are JSON `BackendError` (`errorCode`, `message`, optional
  `requestId`) validated by `schema/sdui-error.schema.json`; unhandled
  exceptions return HTTP 500 with a friendly message and the request id, never
  internals. The client shows its own calm wording and the request id.
- **Version enforcement**: a request with `X-SDUI-Client-Version` below
  `SduiVersion.MIN_CLIENT_API` (currently `3`) is stopped in the `Setup`
  pipeline with `426 Upgrade Required` and a `VersionMismatch` body
  (`serverVersion`, `serverApi`, `clientApi`, `message`, `requestId`).
- **CORS**: `GET`, `POST`, `OPTIONS`; allows `Authorization`, `Content-Type`,
  `Accept-Language`, `X-SDUI-Client-Version`, `X-SDUI-Viewport`,
  `X-Request-Id`, `Cache-Control`, `Last-Event-ID`, `X-Requested-With`; exposes
  `X-Request-Id`; any host (Bearer auth, no cookies).
- **Compression**: gzip priority 1.0, deflate 0.5, minimum 1024 bytes.
- **Caching**: static pages are pre-serialized bytes; dynamic pages are served
  through a bounded response cache of validated bytes (256 entries, two
  generations; key covers path, normalized raw body + JSON content-type,
  language, viewport, structured caller identity, route variant and backend
  stateRevision; skip on external backends or bodies >512 chars). Cache misses
  validate against the page schema and get the app's client TTL when they do
  not declare `cacheSeconds`.

## Endpoints

"Public" means no JWT is required; `JWT optional` means a valid token adds
roles/licenses/username; **Licensed** content routes reject callers whose
signed `licenses` claim lacks the module (or unauthenticated callers when
anonymous modules are disabled, as in production).

| Method | Path | Access | Response |
| --- | --- | --- | --- |
| GET | `/` | Public | Plain text `Hello World!` |
| GET | `/health` | Public | `HealthResponse` (`status: ok`, `instance`, `server`, `api`) |
| GET | `/version` | Public | `ServerVersion` (`server`, `api`, `minClient`) |
| GET | `/theme` | Public | `ThemeConfig` from `theme.json`/`THEME_FILE` |
| GET | `/schema/{file}` | Public | Any bundled JSON Schema document as `application/schema+json` (404 `BackendError` for unknown names) |
| GET/POST | `/content/{route}` | JWT optional; licensed apps need modules | `AppComponent` page JSON |
| POST | `/click{id}` | JWT optional | Legacy click routes (`122`, `112` cached pages; `666`/`777` echo page data; 404 text otherwise) |
| POST | `/capability-result` | Public | Page echoing submitted page data as text (validated page) |
| POST | `/auth/login` | Public, rate-limited | `RouteTokenResponse` (`token`, `validUntil`, `routes`) or `BackendError` |
| POST | `/auth2/login` | Public, rate-limited | Legacy `{"token": "..."}` |
| POST | `/content/contract/pdf` | Licensed `contract` | PDF (requires `name` and `signature` in page data) |
| POST | `/content/revenue/export` | Licensed `revenue` | CSV attachment |
| GET | `/events/notifications` | JWT required | SSE `notification` events (`Notification` JSON in `data`), heartbeat every 15 s |
| GET | `/events/warehouse?warehouse=WH-1` | JWT required | SSE `warehouse` events (`WarehouseEvent` JSON in `data`), heartbeat every 15 s |
| GET | `/hello` | JWT required | Text greeting with remaining token time |
| GET | `/.well-known/jwks.json` | Public | JWKS with the RSA public key (`kid` = `JWT_KEY_ID`) |
| GET | `/location/{name}`, `/type/{name}/edit`, `/type/{name}/list/{page}` | Public | Legacy text/resource demo routes |

Content routes accept `GET` and `POST`; browsers use `POST` (bodies on `GET`
are forbidden there), native clients historically use both. Page data is the
JSON object body. `Content-Length` above 2 MB is rejected with `413`.

### Content pages and modules

| Route | Module | Roles (`appsFor`) | Notes |
| --- | --- | --- | --- |
| `index` | — | any authenticated/role set | Homescreen: tiles filtered by roles + licenses, runtime info; response cache variant is current uptime text. |
| `pos`, `pos/product`, `pos/cart`, `pos/checkout`, `pos/order` | `pos` | `admin`, `pos` | Point of sale, cart, discount, checkout. |
| `revenue`, `revenue/invoice`, `revenue/export` | `revenue` | `admin`, `pos` | Invoices and CSV export. |
| `customers`, `customers/detail` | `customers` | `admin`, `pos`, `delivery`, `inhouse` | CRM list/detail, notes, select mode. |
| `contract`, `contract/list`, `contract/pdf` | `contract` | `admin`, `pos`, `delivery`, `inhouse`, `warehouse`, `user` | Agreements, signature, PDF download. |
| `inventory`, `inventory/item` | `inventory` | `admin`, `warehouse`, `pos` | Stock, reserve/release, movements. |
| `warehouse`, `warehouse/receive`, `warehouse/pallet`, `warehouse/storage`, `warehouse/ship` | `warehouse` | `admin`, `warehouse` | Warehouse operations. |
| `production`, `production/detail` | `production` | `admin`, `inhouse`, `warehouse` | Work orders. |
| `purchasing`, `purchasing/detail` | `purchasing` | `admin`, `warehouse`, `inhouse` | Purchase orders. |
| `delivery`, `delivery/detail` | `delivery` | `admin`, `delivery` | Deliveries, status advance, issues. |
| `service`, `service/detail` | `service` | `admin`, `delivery`, `inhouse`, `pos` | Service tickets. |
| `info` | `info` | `admin`, `pos`, `delivery`, `inhouse`, `warehouse` | Info center. |
| `inhouse`, `inhouse/time` | `inhouse` | `admin`, `inhouse` | Team tasks, time clock, leave requests. |
| `notifications`, `notifications/clear` | `notifications` | `admin`, `pos`, `delivery`, `inhouse`, `warehouse`, `user` | Notifications list/clear. |
| `images` | `images` | `admin`, `user` | Image loading demo (Coil cache). |
| `capabilities` | `capabilities` | `admin`, `user` | Every capability request. |
| `gallery` | `gallery` | `admin`, `user` | Every widget, dialog, toast, sheet; refresh 60 s, cache 300 s. |
| `b`, `a`, `c`, `d`, `e` | — | public playground | Layout/content smoke pages (`a`/`c`/`d` static, `b` localized, `e` echoes text). |
| `island/demo` | — | public | Content fetched by an `ISLAND` section. |

The module map lives in `server/src/main/kotlin/sdui_frontend/pages/Apps.kt`
(`SDUI_APPS`); the same table drives role/license filtering and the route
registry test. Every sub-route belongs to its parent module for licensing.

### Request/response examples

Login (local mock users, `BACKEND_HOST` unset):

```http
POST /auth/login
Content-Type: application/json

{"username":"admin","password":"admin"}
```

```json
{"token":"eyJ...","validUntil":1798500000000,"routes":["index","pos","revenue", "..."]}
```

Wrong password: `401` with `{"errorCode":401,"message":"Incorrect Password."}`;
unknown user: `400` with `{"errorCode":400,"message":"No user ... exists."}`.
With `BACKEND_HOST` set the body is forwarded to `POST https://$BACKEND_HOST/auth/login`
and the backend's `token`/`roles`/`licenses`/`validUntil` are mapped into the
route token response.

Content request:

```http
POST /content/pos/cart
Authorization: Bearer <jwt>
Accept-Language: de
X-SDUI-Client-Version: 3
X-SDUI-Viewport: compact
Content-Type: application/json

{"pos-query":"lamp","cart-qty":"2"}
```

Response: an `AppComponent` tree (see [schema.md](schema.md) and the snapshots
under `server/src/test/resources/protocol/`). A page can declare
`refreshSeconds`, `cacheSeconds`, `live`, `title`; the client caches it up to
`cacheSeconds` when the server is unreachable.

Version mismatch (`X-SDUI-Client-Version: 2`):

```json
{"serverVersion":"2026.12.2","serverApi":3,"clientApi":2,"message":"This app version (2) doesn't match the server version (3, server 2026.12.2). Please update the app so everything works as expected.","requestId":"..."}
```

## Caching and validation internals

- **Static pages** (`CachedPage`, `LocalizedPage`) serialize once and validate
  once when built. Request handling only writes the precomputed byte array.
- **Dynamic pages** (`PageRenderer`/`respondPageCached`) cache validated UTF-8
  bytes in two 128-entry generations (max 256): a hit writes bytes without
  rebuilding the view model, calling the backend, serializing or validating.
  Key: path, raw body normalized (`""`/`{}` share) + JSON Content-Type flag,
  language, viewport, structured verified claims identity or raw header,
  explicit route variant (index uptime), backend `stateRevision`. Any mutation
  bumps revision; a build that mutates during rendering is not stored;
  external backends (`stateRevision = -1`) and bodies >512 chars bypass the
  cache. `preparePage` applies app client TTL when the page has no
  `cacheSeconds`.
- **Validation cache**: on cache misses `pageJson` (`encodeDefaults = true`,
  `explicitNulls = false`, unknown keys ignored) is validated against
  `schema/sdui-page.schema.json`. `SduiSchemaDocument.PAGE` indexes up to 128
  validated JSON strings by a cheap sampled signature and requires exact
  `String.equals`; collisions become misses, invalid JSON is never cached.
- **JWT verification and identity caches**: `JwtAuthenticator` parses the Bearer
  header without regex and caches parsed `AuthenticatedUser` claims by raw
  `Authorization` header until `exp + 3s` (max 512; invalid/no-expiry tokens
  never cached); `CachedJwtVerifier` caches the decoded signature check (max
  512, expiry+3s leeway). Response cache identity uses structured
  `(username, roles, licenses)` rather than raw token text.
- **Backend read cache** (`BackendReadCache`): structured key
  `(app, method, args)` (no delimiter collisions), only active inside a
  content request (`AppScope`) on cache-miss builds or scoped direct handlers
  (`notifications/clear`, `inhouse/time`), TTL from `AppCaches` starting after
  the load completes; only immutable reference data is cached.
- **Schema serving**: `GET /schema/<file>` returns any of the 12 bundled schema
  documents (`sdui-page.schema.json`, `sdui-theme.schema.json`, API payload
  schemas) with `application/schema+json`; unknown names return a normal JSON
  `BackendError`. The schemas are copied from `schema/` into server resources
  by Gradle.

## Observability

- Every request gets a request id (`X-Request-Id` header or generated UUID),
  stored in the MDC as `requestId` and included in `BackendError.requestId`.
- `CallLogging` logs `status method path durationMs` at INFO through a
  non-blocking async Logback appender (`logback.xml`, queue 1024, never blocks).
- `X-SDUI-Instance` identifies the replica; `/health` reports it and the
  server/API versions.
- `ZIPKIN_URL` turns on Zipkin v2 span export (one span per request, name
  `METHOD path`, tags `http.method`, `http.path`, `http.status_code`, `error` on
  5xx); incoming `X-B3-*` headers are honoured and sampled-out stays sampled out.

## Security model

- Stateless tokens: login mints an RS256 JWT carrying `username`, `roles`,
  `licenses` (and expiry); the server verifies signature, issuer, audience and
  expiry against the locally derived public key. Tokens without expiry are
  rejected.
- Role filtering hides app tiles; the signed `licenses` claim is the real
  entitlement checked before any licensed page data is produced. Percent-encoded
  paths are decoded before the check. `allowAnonymousModules` is a test/demo
  switch only.
- Login endpoints are rate-limited per IP (`AUTH_RATE_LIMIT_PER_MIN`) and use
  constant-time password comparison in the mock auth service.
- Error responses carry no stack traces or internals; details stay in the server
  log keyed by request id. See also [scaling.md](scaling.md) for multi-instance
  caveats (per-instance rate limits and caches, shared JWT configuration).

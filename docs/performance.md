# Performance

This page documents how the server and client spend time, what was optimized,
the measured effect, and how to reproduce and tune the numbers. The main
principle is: **keep the JSON Schema contract enforced, but never do the same
work twice for the same payload or token.**

## Measured results

Run with [`scripts/bench-server.sh`](../scripts/bench-server.sh) on the same
machine, against two builds of the server (baseline `79cb23b` and the version
with the optimizations in this document):

- Host: Linux, 14 vCPU (AMD Ryzen 7 255), 13 GiB RAM, loopback networking.
- JDK 21 (Temurin), Ktor CIO 3.6.2, default JVM flags
  (`-XX:MaxRAMPercentage=75`), no TLS, no compression requested.
- `scripts/bench-http.c`: 50 persistent HTTP/1.1 connections, 1 s warm-up per
  endpoint followed by 3 s measured, GET/POST as shown, `Accept-Language: en`,
  `X-SDUI-Client-Version: 3`; `JWT` rows use a token from `/auth/login`.
- Dynamic pages are benchmarked as **repeated identical page state** (the
  common case for polling, refreshes and multiple users); a cache miss still
  validates the page as described below.

| Endpoint | Workload | Before (req/s) | After (req/s) | Change |
| --- | --- | ---: | ---: | ---: |
| `GET /version` | tiny API | 90,861 | 92,035 | ~1.01× |
| `GET /theme` | 511 B theme JSON | 82,733 | 87,349 | ~1.06× |
| `POST /content/a` | static cached page, no JWT | 74,986 | 84,777 | ~1.13× |
| `POST /content/a` | static cached page + JWT | 57,563 | 74,313 | **~1.29×** |
| `POST /content/d` | 9.8 KB static page + JWT | 57,830 | 64,026 | ~1.11× |
| `POST /content/gallery` | 24.5 KB static page + JWT | 46,125 | 50,508 | ~1.10× |
| `POST /content/index` | dynamic page + JWT | 2,982 | 28,680 | **~9.6×** |
| `POST /content/pos` | dynamic page + JWT | 1,768 | 5,071 | **~2.9×** |
| `POST /content/delivery` | dynamic page + JWT | 8,081 | 13,053 | **~1.6×** |
| `POST /content/inventory` | dynamic page + JWT | 2,686 | 9,426 | **~3.5×** |

`GET /health` (68 B) is dominated by scheduling/measurement noise at this
scale and is not used to claim a change. Numbers vary by a few percent with
host load; run the script locally for your machine.

Why the large dynamic-page gains: before, every dynamic page request ran the
full networknt JSON Schema walk (`respondPage`), costing roughly 0.2–1.2 ms of
CPU per page on this host (measured with a 2,000-iteration in-process
microbenchmark):

| Page | Payload | Schema validation (before cache) | JSON encode |
| --- | ---: | ---: | ---: |
| delivery | 5 KB | 0.21 ms | 0.016 ms |
| index | 13.7 KB | 0.68 ms | 0.074 ms |
| inventory | 16 KB | 0.84 ms | 0.051 ms |
| pos | 23.3 KB | 1.18 ms | 0.081 ms |

Repeated identical pages now hit the validated-page cache (a string lookup)
instead of walking the schema; unique page states still pay the validation
cost, which is the intended trade for runtime contract enforcement. See
"Design notes" for why networknt stayed on the server and the KMP validator
stayed on the client.

## What changed

### Server: bounded page-validation cache

`SduiSchemaDocument.PAGE` remembers valid page JSON strings in a bounded
`ConcurrentHashMap` (128 entries, roughly 4 MB at 30 KB/page):

- a hit returns "valid" without walking the schema;
- invalid JSON is **never** cached, so bad pages are still rejected on every
  attempt and errors stay accurate;
- when the cache is full it is cleared, bounding memory and keeping the hot
  path lock-free;
- static `CachedPage`s validate once at build time and populate the cache;
  dynamic `respondPage`s validate through `validateCached`;
- `SduiSchemaDocument.validate` (used by schema/API tests) remains the direct,
  uncached validator.

Code: `server/src/main/kotlin/sdui_frontend/schema/SduiSchema.kt`,
`server/src/main/kotlin/sdui_frontend/pages/PageCache.kt`. Tests:
`SduiSchemaTest.validated page cache remembers valid JSON and never caches invalid JSON`.

### Server: cached JWT verification

Every authenticated content request carried the same JWT; Ktor's JWT provider
re-ran the RSA signature verification for every request. `CachedJwtVerifier`
now wraps the Auth0 verifier:

- a successfully verified token is cached until `exp + 3s` (the same leeway
  the verifier accepts), max 512 entries;
- expired entries are evicted on access; if the cache is full expired entries
  are pruned, then the cache is cleared to stay bounded;
- invalid tokens are never cached and still throw `JWTVerificationException`;
- tokens without `exp` are never cached (they are rejected by the existing
  `validate` hook anyway);
- the result is the same `DecodedJWT`/`JWTPrincipal`; roles/licenses are still
  read from the signed token, so license checks cannot be bypassed. There is no
  token revocation in the protocol (tokens are stateless), and this does not
  add one.

Code: `server/src/main/kotlin/sdui_frontend/security/Security.kt`. Tests:
`JwtVerifierCacheTest` (cache hit, invalid never cached, expiry+leeway re-verify,
bounded size).

### Client: parse each response once

`HttpSduiRepository.decodeSduiPage` used to validate the response text (which
parses it into a `JsonElement` inside `SduiSchemaValidator`) and then decode the
text a second time into `Component`. It now:

1. parses the body text once with `sduiJson.parseToJsonElement`;
2. validates that element with `SduiSchemaValidator.validatePage(element)`;
3. decodes the same element with `sduiJson.decodeFromJsonElement(Component.serializer(), element)`.

Theme responses use the same parse-once path (`validateTheme` then decode).
This halves JSON parsing/allocation per page on every client platform (JVM,
Android, iOS, wasmJs) while keeping the same schema checks and error behavior.

Code: `client/shared/src/commonMain/kotlin/nyx/sdui/network/HttpSduiRepository.kt`,
`client/shared/src/commonMain/kotlin/nyx/sdui/schema/SduiSchemaValidator.kt`.
Tests: `SduiSchemaValidatorTest`, `HttpSduiRepositoryTest`.

### Server: hot-path micro-optimizations

- `Messages.fastFormatMessage` uses a `ThreadLocal<NumberFormat>` instead of
  creating a `NumberFormat` per numeric placeholder (same output semantics;
  existing message tests cover it).
- `moduleForContentPath` skips `split`/percent-decoding for the common path
  without `%` (encoded paths and the license-gate semantics are unchanged; the
  module-license E2E tests cover both).
- Dynamic pages respond with the already encoded JSON string (`respondText`)
  instead of serializing through content negotiation after encoding for
  validation.

### Benchmark tooling

[`scripts/bench-http.c`](../scripts/bench-http.c) is a small multi-threaded
keep-alive HTTP/1.1 load generator, and
[`scripts/bench-server.sh`](../scripts/bench-server.sh) builds/starts the server
(or uses `BENCH_BASE`), logs in as `admin`, compiles the C client and prints
one result line per endpoint. `cc` (or `$CC`) is required.

```sh
# build/starts the server on a free port, runs all rows
scripts/bench-server.sh --seconds 3 --concurrency 50

# benchmark an already running server
BENCH_BASE=http://127.0.0.1:8080 scripts/bench-server.sh --seconds 5 --concurrency 50

# compare a baseline commit
git worktree add /tmp/sdui-base <baseline-commit>
(cd /tmp/sdui-base/server && ./gradlew installDist)
(cd /tmp/sdui-base/server && PORT=18081 build/install/sdui_frontend/bin/sdui_frontend &)
BENCH_BASE=http://127.0.0.1:18081 scripts/bench-server.sh
```

Set `--no-warmup` to measure cold caches (the validation/JWT caches fill during
the warm-up otherwise).

## Design notes and trade-offs

- **Why not drop runtime schema validation?** It is the server-side guarantee
  that a page never reaches a client it cannot render; the cache keeps that
  guarantee without paying it repeatedly. On a cache miss the cost is
  proportional to the page's component count (the page schema has per-type
  `if`/`then` rules for ~25 component types; layout-only pages validate in
  ~0.13 ms base time plus type rules). If a deployment values raw unique-page
  throughput over the runtime check, the validation cache size can be tuned
  upward, or pages can be made static (`CachedPage`) where possible.
- **Server vs client validator**: on the JVM, networknt (used by the server)
  was faster on these pages than the pure-Kotlin optimumcode validator (e.g.
  index 0.68 ms vs 0.85 ms, pos 1.18 ms vs 1.62 ms in the same microbenchmark).
  The client uses optimumcode because it supports every KMP target (JVM,
  Android, iOS, wasmJs) with a `JsonElement` API; the server batch/tests also
  use networknt for Draft 2020-12 compatibility and detailed messages.
- **Where the remaining time goes**: static/localized pages are pre-serialized
  bytes and are limited mostly by the socket/response path; dynamic pages
  rebuild the component tree, call the backend (mock or HTTP) and serialize
  JSON per request, then validate on a validation-cache miss. The validation
  cache does not cache page building or backend calls, only the contract check
  of the resulting JSON.
- **Don't cache mutable data**: `CachedBackendApi`/`BackendReadCache` only cache
  immutable reference reads with per-app TTLs; cart/stock/orders/etc. always
  pass through. The validation cache caches only "this exact JSON satisfied the
  schema", never a response; the JWT cache caches only successful
  verifications until token expiry.
- **Compression and TLS** are not in the table above (the C client requests
  neither). Real clients accept gzip; Ktor compresses responses ≥ 1 KB when
  negotiated. Use `curl --compressed` or a real client for end-to-end latency
  checks.

## Tuning guide

| Symptom | Lever |
| --- | --- |
| Many unique dynamic pages and schema validation shows up in profiles | Increase `SduiSchemaDocument.MAX_VALIDATED_PAGES` (memory ≈ entries × average page size) or pre-render pages as `CachedPage` where they are static/localized. |
| Authenticated traffic is CPU-bound on RSA verify | Already cached per token until `exp + 3s`; token reuse across requests is what makes the cache effective. |
| Backend read latency repeats within seconds | Tune `SDUI_CACHE_<APP>_BACKEND_SECONDS`/`SDUI_CACHE_<APP>_CLIENT_SECONDS` per app (`AppCaches`); never widen caching to mutable reads. |
| Memory pressure on small hosts | Keep `org.gradle.workers.max=2`; for the server use default `-XX:MaxRAMPercentage=75`, one replica per host or smaller `-Xmx`; the validation cache is bounded at 128 entries, JWT cache at 512. |
| High request rate per instance | Run more stateless server replicas behind Caddy (`server/compose.yaml`, `docs/scaling.md`); page caches and read caches are per instance and warm independently. |
| Client feels slow on low-end phones | Parse-once validation is already applied; keep image payloads modest (Coil memory cache 25% + 100 MB disk), list pages via `LazyColumn`/`GRID` and avoid huge page trees; `refreshSeconds`/`live` avoid manual polling. |

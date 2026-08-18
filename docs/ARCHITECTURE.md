# Architecture Overview

## Components

```
                 ┌──────────────┐
   Client  ───▶  │  Spring Boot  │
                 │  (REST API)   │
                 └───┬───────┬───┘
                     │       │
        cache-aside  │       │  async click logging
                     ▼       ▼
              ┌───────────┐ ┌────────────┐
              │   Redis   │ │  Postgres  │
              │ (cache +  │ │ (short_urls,│
              │  rate lim)│ │ click_events)│
              └───────────┘ └────────────┘
```

- **`RedirectController`** — the hot path. `GET /{code}` → cached lookup → 302 → fire-and-forget
  async click log. No synchronous writes on this path.
- **`UrlController`** — CRUD-ish management API: create, metadata, stats, deactivate.
- **`UrlShortenerService`** — owns short-code generation, resolution, expiry, and the Redis
  cache-aside annotations (`@Cacheable`/`@CacheEvict`).
- **`AnalyticsService`** — async click recording (own thread pool, see `AsyncConfig`) and stats
  aggregation queries.
- **`RateLimiterService` + `RateLimitFilter`** — Redis Lua-script-based fixed-window limiter,
  applied only to `POST /api/v1/urls`.
- **Flyway migrations** — versioned schema, `V1` (greenfield core table) then `V2` (brownfield
  analytics + reliability columns), mirroring the actual build order (see `SCENARIOS.md`).

## Tools and AI-assisted execution approach

Built with Claude as an AI pair, working task-by-task rather than generating the whole system
in one shot:

1. Each unit of work (e.g., "implement short-code generation", "add rate limiting") was scoped
   with an explicit intent, constraints, and acceptance criteria before any code was written.
2. Code was generated in small, reviewable chunks (one class or one concern at a time), not as
   a single monolithic dump — this keeps each diff reviewable against its stated intent.
3. Every generated file was reviewed against: does it match the stated constraint, does it
   handle the failure modes we called out, is the trade-off it embodies documented inline.
4. See `AI_TRACEABILITY_LOG.md` for the concern-by-concern breakdown of what was
   AI-generated as-is, what was edited, and what was rejected/redirected, with rationale.

## Key decisions

### Short code generation: sequential base62, not random+retry
Two viable strategies: (a) generate a random string and retry on collision, or (b) encode a
DB-generated sequential id. We chose (b): it's collision-free by construction (no retry loop,
no wasted round-trips as the code space fills), at the cost of codes being sequential and
therefore guessable/enumerable. For a public link shortener without an unguessability
requirement, that trade-off favors (b). If unguessability became a requirement, the fix is to
permute the id space (e.g., Hashids or a Feistel-cipher-based scramble) rather than switch to
random+retry, since it preserves the collision-free guarantee.

### Cache-aside with a 5-minute TTL, not write-through-only
Redis caches `shortCode → ShortUrl` for the redirect path (the highest-QPS read). Writes
(`deactivate`) explicitly evict; the TTL is a backstop for paths that don't go through the
service layer's evict-annotated methods, such as the scheduled expiry sweep. A pure
write-through cache with no TTL would be tighter, but adds coupling risk (every write path must
remember to evict, forever) for a benefit (5 fewer minutes of staleness on an edge case) that
didn't seem worth it here.

### Fixed-window rate limiting via Redis INCR/EXPIRE, not a token bucket
Applied only to `POST /api/v1/urls` (creation), not to redirects — redirects are the
shortener's whole purpose and need to stay fast and open; abuse protection for that path
belongs at the edge/CDN layer in a real deployment. Fixed-window is O(1) memory per key and
simple to reason about; its known weakness (up to ~2x burst across a window boundary) is
acceptable for "stop obvious abuse," not appropriate if this were enforcing a paid-tier quota.

### Async click logging on a dedicated thread pool
`AnalyticsService.recordClickAsync` runs on a bounded pool separate from the servlet
request-handling threads (`AsyncConfig`), with `DiscardOldestPolicy` backpressure. The
guarantee this gives up: under sustained overload, some click events are silently dropped
rather than blocking redirects. That's the correct trade for this system — a lost analytics
row is cheap, a slow redirect is the product failing at its one job.

### Optimistic locking (`@Version`) on `ShortUrl`, but click-count increments bypass it
The entity has a `@Version` column for safe concurrent metadata updates (e.g., two
`deactivate` calls racing). But `incrementClickCount` uses a direct `UPDATE ... SET
click_count = click_count + 1` query instead, deliberately bypassing the version check —
otherwise concurrent redirects on a popular link would throw `OptimisticLockException`
constantly. The `click_events` table remains the lossless source of truth for analytics; the
denormalized counter on `short_urls` is a fast-read convenience that tolerates a rare lost
increment under heavy concurrent write races.

## Trade-offs and known limitations

- No authentication/ownership model — any caller can create, read, or deactivate any short
  URL. Out of scope per the assignment, but the first gap to close before this is
  production-real.
- No multi-region/multi-instance cache-consistency testing — the cache-aside pattern is
  standard and should generalize, but hasn't been load-tested across multiple app instances.
- Rate limiting is IP-based, which is imperfect behind shared NATs/corporate proxies (multiple
  legitimate users sharing one apparent IP). Acceptable for a prototype; a real system would
  layer in API keys or session-based limiting.
- Click-count denormalization can drift very slightly from `click_events` under concurrent
  load (see above) — by design, and self-correcting if you ever need to (a `COUNT(*)` backfill
  against `click_events` would resync it).

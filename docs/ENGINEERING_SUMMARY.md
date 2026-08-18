# Final Engineering Summary

## Plan and rationale

The assignment's single-sentence scenario ("build a URL shortener with core APIs, analytics,
and reliability") was treated as three sequenced increments rather than one flat build:
1. **Greenfield** — core create/redirect contract, because every later decision (analytics
   hook points, rate-limit scope, cache key shape) depends on that contract being stable first.
2. **Brownfield** — analytics and reliability layered on as additive changes (new table, new
   columns, new endpoints) with zero changes to the Scenario 1 API surface or tests.
3. **Ambiguous** — a deliberately underspecified request handled by stating an explicit
   assumption and its alternatives rather than silently picking one.

Stack: Java 17 + Spring Boot 3, Postgres (source of truth, Flyway-versioned schema), Redis
(cache-aside for redirects, rate limiting). See `ARCHITECTURE.md` for the full reasoning behind
each choice.

## Artifacts produced

- Runnable service: `src/main/java/com/schwab/urlshortener/**` (entities, repositories,
  services, controllers, config, exception handling)
- Schema: `src/main/resources/db/migration/V1__*.sql`, `V2__*.sql`
- Tests: `Base62EncoderTest`, `UrlShortenerServiceTest` (unit), `UrlShortenerIntegrationTest`
  (Testcontainers-backed, full stack)
- Infra: `docker-compose.yml`, `Dockerfile`
- Docs: this file, `ARCHITECTURE.md`, `SCENARIOS.md`, `AI_TRACEABILITY_LOG.md`, `README.md`

## Risks, trade-offs, validation — summary

Full detail lives in `ARCHITECTURE.md` ("Trade-offs and known limitations") and per-scenario
validation sections in `SCENARIOS.md`. Headline items:

| Risk / trade-off | Mitigation / why accepted |
|---|---|
| Short codes are sequential → guessable/enumerable | Accepted for a public link shortener; documented fix path (permutation, e.g. Hashids) if unguessability becomes a requirement |
| Click-count denormalized counter can drift under concurrent load | `click_events` table is the lossless source of truth; the counter is a fast-read convenience, not the analytics record of authority |
| Async analytics can silently drop events under sustained overload | Deliberate: a slow/blocked redirect is worse than a lost analytics row for this product |
| Rate limiting is IP-based, fixed-window | Acceptable for abuse protection on the create endpoint; not appropriate as a billing-quota enforcement mechanism as-is |
| No authentication/ownership model | Explicitly out of scope for this exercise; flagged as the top gap before production use |

## Assumptions made

- "Reliability features" was interpreted as caching + rate limiting + async-safe analytics +
  graceful expiry handling, not high-availability/multi-region concerns (out of scope for a
  2–3 day prototype).
- No auth was specified, so none was built — every endpoint is unauthenticated by design, not
  by oversight.
- The ambiguous "make analytics more useful" request was interpreted as asking for a better
  aggregate within existing data, not a new data-collection dimension (see `SCENARIOS.md` §3
  for the full reasoning and the alternatives considered but not built).

## Limitations

- No load/concurrency testing at realistic production QPS.
- No multi-instance cache-consistency verification.
- Rate limiter and cache have not been tested under Redis failure/failover conditions — a
  Redis outage would currently make the create-endpoint rate limiter and the redirect cache
  both fail; the correct behavior (fail-open vs. fail-closed) was not decided, and should be
  before this goes further than a prototype.
- Swagger/OpenAPI docs are auto-generated from the controllers and have not been hand-reviewed
  for completeness of examples/descriptions.

## What I'd do differently with more time

- Decide and implement explicit fail-open/fail-closed behavior for Redis unavailability.
- Add contract tests for the OpenAPI spec so the documented API can't silently drift from the
  implementation.
- Load-test the redirect path specifically, since it's the one endpoint whose performance
  characteristics actually matter for this product's core value proposition.

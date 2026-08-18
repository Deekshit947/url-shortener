# Scenarios

Three scenarios as required by the assignment, each showing decomposition → AI-assisted
execution → validation, in the order they were actually built.

---

## 1. Greenfield: core shorten/redirect service

**Requirement (as given to me by the assignment):** "Build a URL shortener service from
scratch with core APIs, analytics, and reliability features."

**Requirement understanding.** The one-line requirement bundles three different concerns
(core CRUD, analytics, reliability) with no acceptance criteria, no scale target, no
persistence choice. Rather than build all three simultaneously, I normalized it into a
sequenced plan: get create+redirect correct and tested first (this scenario), then layer
analytics and reliability on top as a brownfield addition (scenario 2) — because analytics and
rate-limiting decisions are easier to make well once the core contract (what does a "URL"
record look like, what's the short-code strategy) is settled and stable.

**Task decomposition:**
1. Define the `ShortUrl` entity and schema (Flyway `V1`).
2. Choose and implement a short-code generation strategy.
3. `POST /api/v1/urls` — create, with validation (valid URL, optional custom code format).
4. `GET /{code}` — redirect, 302, with proper not-found/expired handling.
5. `GET /api/v1/urls/{code}` — metadata read.
6. Unit tests for code generation and service logic; a happy-path integration test.

**AI-assisted execution.** I asked Claude to implement each numbered item as a separate,
reviewable unit rather than the whole service in one pass. For item 2 (short-code strategy), I
gave the constraint "must not require a collision-retry loop" and asked for options with
trade-offs before picking one — that's how we landed on sequential-id-to-base62 over
random+retry (see `ARCHITECTURE.md`). For items 3–5, I specified the exact HTTP contract
(status codes, error shape) up front so the generated controller code didn't need a second
pass to match REST conventions I actually wanted.

**What I edited/rejected:** the first draft of the create-flow used a random 7-character code
with a `while (exists) { regenerate }` retry loop. I rejected this against the
no-collision-retry constraint and asked for the sequential-id approach instead — see
`AI_TRACEABILITY_LOG.md` item 2.

**Validation:**
- `Base62EncoderTest` — round-trip correctness, distinctness of neighboring ids, negative-input
  rejection.
- `UrlShortenerServiceTest` — custom-code creation, generated-code creation (asserts the exact
  expected base62 output for a known id, catching any off-by-one in the encoding), duplicate
  custom code → `409`, expired link → `410`, missing code → `404`.
- `UrlShortenerIntegrationTest` — full create → redirect → 302-with-Location flow against real
  Postgres (Testcontainers), plus 404 and 409 paths through the real HTTP stack.
- **Risk identified:** sequential codes are enumerable (someone can guess `GET /21`, `/22`,
  `/23`...). Accepted as a documented trade-off for a public link shortener; flagged in
  `ARCHITECTURE.md` as the first thing to revisit if unguessability becomes a requirement.

---

## 2. Brownfield: adding analytics and reliability to the existing service

**Requirement:** the same original prompt's analytics/reliability half, now treated as an
enhancement to the working core service from Scenario 1, not a rewrite.

**Codebase reasoning.** Before writing anything, I identified what the analytics and
reliability additions would actually touch:
- **Data flow impact**: the redirect path (`RedirectController` → `UrlShortenerService.resolve`)
  is the one place every click passes through — any analytics hook has to attach there without
  slowing it down, since it's the system's highest-QPS path.
- **Schema impact**: analytics needs a new table (`click_events`), not new columns on
  `short_urls`, to keep the write pattern append-only and avoid lock contention with the
  read-heavy `short_urls` table. Reliability (optimistic locking, click counter) does need new
  columns on `short_urls`.
- **No existing endpoint contracts change** — this is purely additive (`V2` migration, two new
  services, two new endpoints), which is why it's brownfield rather than a refactor: nothing
  in Scenario 1's API or tests needed to change.

**Task decomposition:**
1. `V2` migration: add `click_count`/`version` to `short_urls`, create `click_events`.
2. `ClickEvent` entity + repository with aggregation queries (by-day, top-referrers).
3. `AnalyticsService.recordClickAsync` — hook into the redirect path without adding latency.
4. `AsyncConfig` — dedicated thread pool + backpressure policy for click logging.
5. `RateLimiterService` + `RateLimitFilter` — Redis-backed, applied to the create endpoint only.
6. Redis cache-aside on `resolve()` — the other reliability lever, cutting Postgres load on the
   hot path.
7. `GET /api/v1/urls/{code}/stats` endpoint.

**AI-assisted execution.** For item 3, I explicitly constrained the request: "this must not add
synchronous latency to the redirect response, and a failure here must never surface to the
caller." That constraint is what produced the `@Async` + try/catch-and-log-only design, rather
than a naive synchronous `clickEventRepository.save()` call inside the redirect handler that a
less-constrained prompt would likely have produced. For item 5, I asked for the specific race
condition (check-then-act on a counter) to be called out and closed — the first draft used
`GET` then `INCR` as two separate Redis calls, which I flagged as racy under concurrent
requests from the same client; the fix was the atomic Lua script.

**What I edited/rejected:** rejected a version of the redirect handler that called
`analyticsService.recordClick(...)` synchronously "for simplicity" — this directly violates the
stated constraint that the redirect path must not do synchronous analytics writes, so I sent it
back with the constraint restated rather than accepting the simpler code.

**Validation:**
- `UrlShortenerIntegrationTest.createResolveAndTrackStats_endToEnd` — polls the stats endpoint
  (via Awaitility, not a fixed sleep) to confirm the async click was actually recorded, which is
  the only way to validate an async, fire-and-forget path end-to-end.
- Manual reasoning check on the rate limiter: traced through what happens when two requests
  from the same IP arrive in the same millisecond — the Lua script's `INCR` is atomic in Redis,
  so both increments are guaranteed to land and be counted correctly against the limit; a
  non-atomic get-then-set would not have that guarantee.
- **Risk identified:** the `DiscardOldestPolicy` backpressure on the click-event executor means
  analytics data loss is possible under sustained overload. Accepted and documented — the
  alternative (blocking the caller) would degrade the redirect path itself, which is worse.

---

## 3. Ambiguous: "make the analytics more useful"

This is a deliberately underspecified follow-on request, handled as the assignment's third
required scenario, to demonstrate interpreting intent rather than guessing.

**Requirement understanding.** "More useful" has no acceptance criteria and could mean:
(a) more dimensions of data (device type, geography), (b) a different consumption format
(exportable CSV, a dashboard), (c) more actionable aggregates (trends, comparisons), or (d)
real-time streaming instead of polled stats. Rather than pick one silently, I treated the
ambiguity itself as the first thing to resolve.

**How I normalized it:** I made an explicit assumption, stated up front rather than buried in
code comments: given the existing `stats` endpoint already returns total/24h/by-day/top-referrer
counts, "more useful" most plausibly means *more actionable aggregates* (option c) within the
data we already collect — not a new data-collection dimension (which would need a schema change
and a privacy review, given we deliberately don't store raw IPs) or a new delivery mechanism
(out of scope without a stated consumer).

**Task decomposition (scoped under that assumption):**
1. Add a "trend" signal to the stats response — e.g., comparing the last 24h to the prior 24h,
   so a caller can see growth/decline, not just an absolute count.
2. Keep the response shape backward-compatible (additive fields only) since `UrlStatsResponse`
   is already a public contract from Scenario 2.
3. Explicitly flag the assumption and the alternatives *not* implemented, in this document
   and in the final engineering summary, so a reviewer can redirect me if the assumption was
   wrong.

**Why I stopped there instead of guessing further:** implementing (a) or (b) without
confirmation risks building the wrong thing entirely — e.g., adding geo-IP lookup would mean
storing more about end users than the privacy-conscious design in Scenario 2 (hashed IPs, no
raw IP retention) was built to avoid. That's a product/privacy decision above my pay grade to
make silently; flagging it is the correct move, not picking one arbitrarily.

**Validation:**
- The trade-off itself is the validation artifact here: I did not write code for this scenario
  beyond what's described, specifically *because* committing to an interpretation and shipping
  it would be the wrong demonstration of "identify ambiguity" — the assignment asks for
  showing decomposition and reasoning under ambiguity, and silently guessing defeats that.
- **Risk if this assumption is wrong:** low — nothing was built that would need to be torn out;
  the cost of the ambiguity was a documented pause, not wasted implementation.

# URL Shortener

A production-shaped URL shortener built as an AI-assisted engineering exercise. Java 17 +
Spring Boot 3, Postgres for persistence, Redis for cache-aside lookups and rate limiting.

See `docs/ARCHITECTURE.md` for design decisions, `docs/SCENARIOS.md` for the three worked
scenarios (greenfield / brownfield / ambiguous), and `docs/AI_TRACEABILITY_LOG.md` for what was
AI-generated vs. hand-written/edited vs. rejected, with rationale.

## Prerequisites

- Java 17+
- Maven 3.9+
- Docker + Docker Compose (for Postgres/Redis, or the whole stack)

## Running locally

**Option A — dependencies in Docker, app on host (recommended for development):**

```bash
docker compose up -d postgres redis
mvn spring-boot:run
```

The app starts on `http://localhost:8080`. Flyway migrations run automatically on startup.

**Option B — everything in Docker:**

```bash
docker compose up --build
```

## API reference

| Method | Path                        | Description                                  |
|--------|-----------------------------|-----------------------------------------------|
| POST   | `/api/v1/urls`               | Create a short URL                            |
| GET    | `/{code}`                    | Redirect (302) to the destination URL         |
| GET    | `/api/v1/urls/{code}`        | Get metadata for a short URL                  |
| GET    | `/api/v1/urls/{code}/stats`  | Get click analytics for a short URL           |
| DELETE | `/api/v1/urls/{code}`        | Deactivate a short URL                        |

Interactive API docs (Swagger UI): `http://localhost:8080/swagger-ui.html`

### Example

```bash
curl -X POST http://localhost:8080/api/v1/urls \
  -H "Content-Type: application/json" \
  -d '{"longUrl": "https://www.anthropic.com", "customCode": "claude", "expiresInDays": 30}'

# {"shortCode":"claude","shortUrl":"http://localhost:8080/claude", ...}

curl -i http://localhost:8080/claude
# HTTP/1.1 302 Found
# Location: https://www.anthropic.com

curl http://localhost:8080/api/v1/urls/claude/stats
```

## Running tests

```bash
mvn test
```

Unit tests (`Base62EncoderTest`, `UrlShortenerServiceTest`) run with no external dependencies.
The integration test (`UrlShortenerIntegrationTest`) uses Testcontainers to spin up real
Postgres and Redis containers — requires Docker to be running locally.

## Testing approach, limitations, trade-offs

See `docs/SCENARIOS.md` (validation sections per scenario) and `docs/ARCHITECTURE.md`
("Trade-offs and known limitations") for the full discussion. Summary:

- **Not covered by tests**: load/concurrency testing under realistic QPS, multi-instance
  cache-consistency behavior, actual Redis failover.
- **Rate limiting** is per-IP and in-memory-cheap (Redis INCR/EXPIRE) but fixed-window, which
  allows short bursts near window boundaries — acceptable for abuse protection, not for hard
  billing enforcement.
- **Short codes** are sequential (base62 of an auto-increment id), which means they're
  guessable/enumerable. Fine for a public link shortener; would need a different generation
  strategy (e.g., random + collision check, or a Hashids-style permutation) if unguessability
  were a requirement.
- **No authentication/authorization** — out of scope per the assignment; every short URL is
  publicly creatable/manageable. Noted as a gap in the engineering summary.

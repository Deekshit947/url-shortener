-- Brownfield: adds click analytics and the columns needed for safe concurrent updates
-- (optimistic-lock version) and efficient expiry sweeping, without touching the existing
-- short_code/long_url contract that the greenfield API already shipped.

ALTER TABLE short_urls
    ADD COLUMN click_count BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN version     BIGINT NOT NULL DEFAULT 0;

-- Partial index: only active links are ever scanned by the expiry-sweep job, so indexing
-- inactive rows would be pure overhead.
CREATE INDEX idx_short_urls_expires_at ON short_urls (expires_at) WHERE active = TRUE;

CREATE TABLE click_events (
    id          BIGSERIAL PRIMARY KEY,
    short_code  VARCHAR(16)  NOT NULL,
    clicked_at  TIMESTAMPTZ  NOT NULL,
    referrer    VARCHAR(512),
    user_agent  VARCHAR(512),
    ip_hash     VARCHAR(64)
);

CREATE INDEX idx_click_events_short_code_clicked_at ON click_events (short_code, clicked_at);

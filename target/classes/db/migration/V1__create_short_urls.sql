-- Greenfield: core table backing the shorten/redirect APIs.
CREATE TABLE short_urls (
    id           BIGSERIAL PRIMARY KEY,
    short_code   VARCHAR(16)   NOT NULL,
    long_url     VARCHAR(2048) NOT NULL,
    created_at   TIMESTAMPTZ   NOT NULL,
    expires_at   TIMESTAMPTZ,
    active       BOOLEAN       NOT NULL DEFAULT TRUE
);

CREATE UNIQUE INDEX idx_short_urls_short_code ON short_urls (short_code);

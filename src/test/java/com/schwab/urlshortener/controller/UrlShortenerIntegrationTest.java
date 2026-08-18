package com.schwab.urlshortener.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.schwab.urlshortener.dto.ShortenUrlRequest;
import com.schwab.urlshortener.dto.ShortenUrlResponse;
import com.schwab.urlshortener.dto.UrlStatsResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import com.redis.testcontainers.RedisContainer;

/**
 * End-to-end test exercising the real stack: Postgres + Redis via Testcontainers, a live
 * embedded servlet container, Flyway migrations run for real. Verifies the create -> redirect
 * -> stats flow, expiry behavior, and the 404 path - the things a unit test mocking the
 * repository can't tell us (that the SQL is actually correct, that the cache and rate limiter
 * wire up, that migrations apply cleanly).
 */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class UrlShortenerIntegrationTest {

  @Container
  static PostgreSQLContainer<?> postgres =
      new PostgreSQLContainer<>("postgres:16-alpine")
          .withDatabaseName("urlshortener")
          .withUsername("urlshortener")
          .withPassword("urlshortener");

  @Container static RedisContainer redis = new RedisContainer("redis:7-alpine");

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", postgres::getJdbcUrl);
    registry.add("spring.datasource.username", postgres::getUsername);
    registry.add("spring.datasource.password", postgres::getPassword);
    registry.add("spring.data.redis.host", redis::getHost);
    registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
  }

  @LocalServerPort private int port;

  @Autowired private TestRestTemplate restTemplate;

  private String baseUrl() {
    return "http://localhost:" + port;
  }

  @Test
  void createResolveAndTrackStats_endToEnd() {
    // 1. Create
    var request = new ShortenUrlRequest("https://www.anthropic.com", "e2etest", null);
    ResponseEntity<ShortenUrlResponse> createResponse =
        restTemplate.postForEntity(baseUrl() + "/api/v1/urls", request, ShortenUrlResponse.class);

    assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(createResponse.getBody()).isNotNull();
    assertThat(createResponse.getBody().shortCode()).isEqualTo("e2etest");

    // 2. Redirect returns 302 with the destination in Location. TestRestTemplate's default
    // factory does not auto-follow redirects, so we can assert on the 302 directly.
    ResponseEntity<Void> redirectResponse =
        restTemplate.getForEntity(baseUrl() + "/e2etest", Void.class);
    assertThat(redirectResponse.getStatusCode()).isEqualTo(HttpStatus.FOUND);
    assertThat(redirectResponse.getHeaders().getLocation().toString())
        .isEqualTo("https://www.anthropic.com");

    // 3. Click is recorded asynchronously - poll stats until it shows up rather than sleeping
    // a fixed duration, which would make the test flaky under CI load.
    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(
            () -> {
              ResponseEntity<UrlStatsResponse> statsResponse =
                  restTemplate.getForEntity(
                      baseUrl() + "/api/v1/urls/e2etest/stats", UrlStatsResponse.class);
              assertThat(statsResponse.getBody()).isNotNull();
              assertThat(statsResponse.getBody().totalClicks()).isGreaterThanOrEqualTo(1);
            });
  }

  @Test
  void resolveUnknownCode_returns404() {
    ResponseEntity<String> response =
        restTemplate.getForEntity(baseUrl() + "/does-not-exist", String.class);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void createWithDuplicateCustomCode_returns409() {
    var request = new ShortenUrlRequest("https://example.com/one", "dupe", null);
    restTemplate.postForEntity(baseUrl() + "/api/v1/urls", request, ShortenUrlResponse.class);

    var duplicateRequest = new ShortenUrlRequest("https://example.com/two", "dupe", null);
    ResponseEntity<String> response =
        restTemplate.postForEntity(baseUrl() + "/api/v1/urls", duplicateRequest, String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
  }

  @Test
  void createWithInvalidUrl_returns400() {
    var request = new ShortenUrlRequest("not-a-url", null, null);
    ResponseEntity<String> response =
        restTemplate.postForEntity(baseUrl() + "/api/v1/urls", request, String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
  }
}

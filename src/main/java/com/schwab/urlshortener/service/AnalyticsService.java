package com.schwab.urlshortener.service;

import com.schwab.urlshortener.dto.UrlStatsResponse;
import com.schwab.urlshortener.model.entity.ClickEvent;
import com.schwab.urlshortener.repository.ClickEventRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsService {

  private final ClickEventRepository clickEventRepository;
  private final UrlShortenerService urlShortenerService;

  private static final int DAYS_OF_HISTORY = 14;
  private static final int TOP_REFERRERS_LIMIT = 5;

  /**
   * Records a click off the request thread. Runs on the dedicated {@code clickEventExecutor}
   * pool (see AsyncConfig) so a slow or backed-up analytics write never adds latency to the
   * redirect response the end user is waiting on.
   */
  @Async("clickEventExecutor")
  public void recordClickAsync(String shortCode, String referrer, String userAgent, String clientIp) {
    try {
      ClickEvent event =
          ClickEvent.builder()
              .shortCode(shortCode)
              .clickedAt(Instant.now())
              .referrer(truncate(referrer, 512))
              .userAgent(truncate(userAgent, 512))
              .ipHash(hashIp(clientIp))
              .build();
      clickEventRepository.save(event);
      urlShortenerService.incrementClickCount(shortCode);
    } catch (Exception e) {
      // Analytics is best-effort by design: a failure here must never surface to the caller
      // or affect the redirect that already happened. Logged for operational visibility only.
      log.warn("Failed to record click event for {}: {}", shortCode, e.getMessage());
    }
  }

  public UrlStatsResponse getStats(String shortCode) {
    // Ensures the code exists / is a real short URL before reporting stats on it.
    urlShortenerService.getMetadata(shortCode);

    long totalClicks = clickEventRepository.countByShortCode(shortCode);
    long last24h =
        clickEventRepository.countByShortCodeAndClickedAtAfter(
            shortCode, Instant.now().minus(24, ChronoUnit.HOURS));

    List<UrlStatsResponse.DailyClickCount> byDay =
        clickEventRepository
            .countClicksByDay(shortCode, Instant.now().minus(DAYS_OF_HISTORY, ChronoUnit.DAYS))
            .stream()
            .map(row -> new UrlStatsResponse.DailyClickCount(String.valueOf(row[0]), ((Number) row[1]).longValue()))
            .toList();

    List<UrlStatsResponse.ReferrerCount> topReferrers =
        clickEventRepository.topReferrers(shortCode).stream()
            .limit(TOP_REFERRERS_LIMIT)
            .map(row -> new UrlStatsResponse.ReferrerCount((String) row[0], ((Number) row[1]).longValue()))
            .toList();

    return new UrlStatsResponse(shortCode, totalClicks, last24h, byDay, topReferrers);
  }

  private String hashIp(String ip) {
    if (ip == null) {
      return null;
    }
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(ip.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash).substring(0, 32);
    } catch (NoSuchAlgorithmException e) {
      return null;
    }
  }

  private String truncate(String value, int maxLen) {
    if (value == null) {
      return null;
    }
    return value.length() <= maxLen ? value : value.substring(0, maxLen);
  }
}

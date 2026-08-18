package com.schwab.urlshortener.controller;

import com.schwab.urlshortener.model.entity.ShortUrl;
import com.schwab.urlshortener.service.AnalyticsService;
import com.schwab.urlshortener.service.UrlShortenerService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Handles the redirect path: {@code GET /{code}} -> 302 to the destination URL. This is the
 * highest-traffic endpoint in the system, so it stays minimal: one cached lookup, one async
 * fire-and-forget for analytics, no synchronous DB write on the critical path.
 */
@RestController
@RequiredArgsConstructor
public class RedirectController {

  private final UrlShortenerService urlShortenerService;
  private final AnalyticsService analyticsService;

  @GetMapping("/{code}")
  public ResponseEntity<Void> redirect(@PathVariable String code, HttpServletRequest request) {
    ShortUrl shortUrl = urlShortenerService.resolve(code);

    analyticsService.recordClickAsync(
        code, request.getHeader("Referer"), request.getHeader("User-Agent"), clientIp(request));

    return ResponseEntity.status(HttpStatus.FOUND)
        .header(HttpHeaders.LOCATION, shortUrl.getLongUrl())
        .build();
  }

  private String clientIp(HttpServletRequest request) {
    String forwardedFor = request.getHeader("X-Forwarded-For");
    if (forwardedFor != null && !forwardedFor.isBlank()) {
      return forwardedFor.split(",")[0].trim();
    }
    return request.getRemoteAddr();
  }
}

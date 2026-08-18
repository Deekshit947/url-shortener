package com.schwab.urlshortener.controller;

import com.schwab.urlshortener.dto.ShortenUrlRequest;
import com.schwab.urlshortener.dto.ShortenUrlResponse;
import com.schwab.urlshortener.dto.UrlMetadataResponse;
import com.schwab.urlshortener.dto.UrlStatsResponse;
import com.schwab.urlshortener.service.AnalyticsService;
import com.schwab.urlshortener.service.UrlShortenerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/urls")
@RequiredArgsConstructor
public class UrlController {

  private final UrlShortenerService urlShortenerService;
  private final AnalyticsService analyticsService;

  @PostMapping
  public ResponseEntity<ShortenUrlResponse> create(@Valid @RequestBody ShortenUrlRequest request) {
    ShortenUrlResponse response = urlShortenerService.createShortUrl(request);
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @GetMapping("/{code}")
  public ResponseEntity<UrlMetadataResponse> getMetadata(@PathVariable String code) {
    return ResponseEntity.ok(urlShortenerService.getMetadata(code));
  }

  @GetMapping("/{code}/stats")
  public ResponseEntity<UrlStatsResponse> getStats(@PathVariable String code) {
    return ResponseEntity.ok(analyticsService.getStats(code));
  }

  @DeleteMapping("/{code}")
  public ResponseEntity<Void> deactivate(@PathVariable String code) {
    urlShortenerService.deactivate(code);
    return ResponseEntity.noContent().build();
  }
}

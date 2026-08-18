package com.schwab.urlshortener.service;

import com.schwab.urlshortener.config.CacheConfig;
import com.schwab.urlshortener.dto.ShortenUrlRequest;
import com.schwab.urlshortener.dto.ShortenUrlResponse;
import com.schwab.urlshortener.dto.UrlMetadataResponse;
import com.schwab.urlshortener.exception.CustomCodeTakenException;
import com.schwab.urlshortener.exception.UrlExpiredException;
import com.schwab.urlshortener.exception.UrlNotFoundException;
import com.schwab.urlshortener.model.entity.ShortUrl;
import com.schwab.urlshortener.repository.ShortUrlRepository;
import com.schwab.urlshortener.util.Base62Encoder;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UrlShortenerService {

  private final ShortUrlRepository repository;

  @Value("${app.base-url}")
  private String baseUrl;

  /**
   * Creates a short URL. Two code-generation paths:
   * <ul>
   *   <li>Custom code: caller-supplied, checked for uniqueness up front. There's a narrow
   *       TOCTOU race between the existence check and the insert under concurrent identical
   *       requests; we rely on the DB unique constraint on {@code short_code} as the actual
   *       guarantee and translate its violation into {@link CustomCodeTakenException}.</li>
   *   <li>Generated code: insert first (with a temporary placeholder code), then base62-encode
   *       the resulting auto-increment id and update the row. This guarantees uniqueness with
   *       no retry loop, at the cost of one extra UPDATE per creation - judged a good trade-off
   *       versus a random-code-plus-collision-retry approach whose worst case degrades under
   *       high write volume as the code space fills up.</li>
   * </ul>
   */
  @Transactional
  public ShortenUrlResponse createShortUrl(ShortenUrlRequest request) {
    Instant now = Instant.now();
    Instant expiresAt =
        request.expiresInDays() == null
            ? null
            : now.plus(request.expiresInDays(), ChronoUnit.DAYS);

    if (request.customCode() != null) {
      if (repository.existsByShortCode(request.customCode())) {
        throw new CustomCodeTakenException(request.customCode());
      }
      ShortUrl entity =
          ShortUrl.builder()
              .shortCode(request.customCode())
              .longUrl(request.longUrl())
              .createdAt(now)
              .expiresAt(expiresAt)
              .active(true)
              .build();
      try {
        // saveAndFlush (not save) is required here: under @Transactional, a plain save() only
        // queues the INSERT and Hibernate may not actually execute it - and so may not throw
        // the unique-constraint violation - until the transaction commits, well after this
        // catch block has already been skipped. Flushing forces the INSERT (and any
        // constraint violation) to happen synchronously, where we can actually catch it.
        repository.saveAndFlush(entity);
      } catch (org.springframework.dao.DataIntegrityViolationException e) {
        throw new CustomCodeTakenException(request.customCode());
      }
      return toResponse(entity);
    }

    // Placeholder code satisfies the NOT NULL/UNIQUE constraint until we know the real id;
    // "~pending~" prefix can never collide with base62 output (which never contains '~').
    ShortUrl entity =
        ShortUrl.builder()
            .shortCode("~pending~" + java.util.UUID.randomUUID())
            .longUrl(request.longUrl())
            .createdAt(now)
            .expiresAt(expiresAt)
            .active(true)
            .build();
    entity = repository.save(entity);
    String generatedCode = Base62Encoder.encode(entity.getId());
    entity.setShortCode(generatedCode);
    repository.save(entity);

    return toResponse(entity);
  }

  /**
   * Resolves a short code to its destination, for the redirect hot path. Cached in Redis
   * (cache-aside) since this is the highest-QPS read in the system.
   */
  @Cacheable(value = CacheConfig.URL_CACHE, key = "#shortCode", unless = "#result == null")
  public ShortUrl resolve(String shortCode) {
    ShortUrl entity =
        repository
            .findByShortCodeAndActiveTrue(shortCode)
            .orElseThrow(() -> new UrlNotFoundException(shortCode));
    if (entity.isExpired()) {
      throw new UrlExpiredException(shortCode);
    }
    return entity;
  }

  public UrlMetadataResponse getMetadata(String shortCode) {
    ShortUrl entity =
        repository.findByShortCode(shortCode).orElseThrow(() -> new UrlNotFoundException(shortCode));
    return new UrlMetadataResponse(
        entity.getShortCode(),
        entity.getLongUrl(),
        entity.getCreatedAt(),
        entity.getExpiresAt(),
        entity.isActive(),
        entity.getClickCount());
  }

  @Transactional
  @CacheEvict(value = CacheConfig.URL_CACHE, key = "#shortCode")
  public void deactivate(String shortCode) {
    ShortUrl entity =
        repository.findByShortCode(shortCode).orElseThrow(() -> new UrlNotFoundException(shortCode));
    entity.setActive(false);
    repository.save(entity);
  }

  @Transactional
  public void incrementClickCount(String shortCode) {
    repository.incrementClickCount(shortCode);
  }

  /**
   * Sweeps expired-but-still-active links hourly, marking them inactive so the metadata/stats
   * endpoints reflect reality even for codes nobody has clicked since expiry (the lazy check in
   * {@link #resolve} handles the redirect path immediately; this handles the "at rest" case).
   */
  @Scheduled(fixedDelayString = "PT1H")
  @Transactional
  public void deactivateExpiredLinks() {
    var expired = repository.findByActiveTrueAndExpiresAtBefore(Instant.now());
    if (expired.isEmpty()) {
      return;
    }
    expired.forEach(u -> u.setActive(false));
    repository.saveAll(expired);
    log.info("Deactivated {} expired short URLs", expired.size());
  }

  private ShortenUrlResponse toResponse(ShortUrl entity) {
    return new ShortenUrlResponse(
        entity.getShortCode(),
        baseUrl + "/" + entity.getShortCode(),
        entity.getLongUrl(),
        entity.getCreatedAt(),
        entity.getExpiresAt());
  }
}

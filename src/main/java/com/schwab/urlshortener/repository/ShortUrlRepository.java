package com.schwab.urlshortener.repository;

import com.schwab.urlshortener.model.entity.ShortUrl;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShortUrlRepository extends JpaRepository<ShortUrl, Long> {

  Optional<ShortUrl> findByShortCodeAndActiveTrue(String shortCode);

  Optional<ShortUrl> findByShortCode(String shortCode);

  boolean existsByShortCode(String shortCode);

  /**
   * Atomic increment to avoid read-modify-write races under concurrent redirects. Bypasses
   * JPA's optimistic-lock version check by design - lost updates on a simple counter are an
   * acceptable trade-off for avoiding OptimisticLockException storms at high redirect volume;
   * the {@code click_events} table remains the authoritative, non-lossy source for analytics.
   */
  @Modifying
  @Query("UPDATE ShortUrl s SET s.clickCount = s.clickCount + 1 WHERE s.shortCode = :shortCode")
  int incrementClickCount(@Param("shortCode") String shortCode);

  List<ShortUrl> findByActiveTrueAndExpiresAtBefore(Instant cutoff);
}

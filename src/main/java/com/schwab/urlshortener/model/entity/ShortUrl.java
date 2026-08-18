package com.schwab.urlshortener.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Persistent record mapping a short code to its destination URL.
 *
 * <p>The primary key {@code id} is a DB-generated sequence value which is deterministically
 * encoded to {@code shortCode} (base62). This avoids the collision-and-retry loop that a
 * purely-random code generator would need, at the cost of codes being sequential/guessable.
 * See docs/ARCHITECTURE.md "Short code generation" for the trade-off discussion.
 */
@Entity
@Table(
    name = "short_urls",
    indexes = {
      @Index(name = "idx_short_urls_short_code", columnList = "short_code", unique = true),
      @Index(name = "idx_short_urls_expires_at", columnList = "expires_at")
    })
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShortUrl {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "short_code", nullable = false, unique = true, length = 16)
  private String shortCode;

  @Column(name = "long_url", nullable = false, length = 2048)
  private String longUrl;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "expires_at")
  private Instant expiresAt;

  @Column(name = "active", nullable = false)
  @Builder.Default
  private boolean active = true;

  /**
   * Denormalized running total, updated asynchronously on each click. Kept alongside the
   * {@link ClickEvent} table (source of truth for detailed analytics) purely so the metadata
   * endpoint can return a click count without an aggregate query on every read.
   */
  @Column(name = "click_count", nullable = false)
  @Builder.Default
  private long clickCount = 0L;

  /** Optimistic locking to keep concurrent click-count increments safe without row locks. */
  @Version
  @Column(name = "version")
  private Long version;

  public boolean isExpired() {
    return expiresAt != null && Instant.now().isAfter(expiresAt);
  }
}

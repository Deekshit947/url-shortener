package com.schwab.urlshortener.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A single redirect/click event, recorded asynchronously so the redirect hot path is never
 * blocked on analytics writes. IP addresses are hashed (not stored raw) to avoid retaining PII
 * we don't need.
 */
@Entity
@Table(
    name = "click_events",
    indexes = {
      @Index(name = "idx_click_events_short_code_clicked_at", columnList = "short_code, clicked_at")
    })
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClickEvent {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "short_code", nullable = false, length = 16)
  private String shortCode;

  @Column(name = "clicked_at", nullable = false)
  private Instant clickedAt;

  @Column(name = "referrer", length = 512)
  private String referrer;

  @Column(name = "user_agent", length = 512)
  private String userAgent;

  /** SHA-256 hash of the client IP, truncated. Used for rough unique-visitor counts only. */
  @Column(name = "ip_hash", length = 64)
  private String ipHash;
}

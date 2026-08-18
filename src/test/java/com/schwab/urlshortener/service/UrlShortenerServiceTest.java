package com.schwab.urlshortener.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.schwab.urlshortener.dto.ShortenUrlRequest;
import com.schwab.urlshortener.exception.CustomCodeTakenException;
import com.schwab.urlshortener.exception.UrlExpiredException;
import com.schwab.urlshortener.exception.UrlNotFoundException;
import com.schwab.urlshortener.model.entity.ShortUrl;
import com.schwab.urlshortener.repository.ShortUrlRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UrlShortenerServiceTest {

  @Mock private ShortUrlRepository repository;

  @InjectMocks private UrlShortenerService service;

  @BeforeEach
  void setUp() {
    ReflectionTestUtils.setField(service, "baseUrl", "http://short.ly");
  }

  @Test
  void createShortUrl_withCustomCode_savesAndReturnsIt() {
    var request = new ShortenUrlRequest("https://example.com/very/long/path", "mycode", null);
    when(repository.existsByShortCode("mycode")).thenReturn(false);
    when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

    var response = service.createShortUrl(request);

    assertThat(response.shortCode()).isEqualTo("mycode");
    assertThat(response.shortUrl()).isEqualTo("http://short.ly/mycode");
    assertThat(response.longUrl()).isEqualTo("https://example.com/very/long/path");
  }

  @Test
  void createShortUrl_withCustomCodeAlreadyTaken_throws() {
    var request = new ShortenUrlRequest("https://example.com", "taken", null);
    when(repository.existsByShortCode("taken")).thenReturn(true);

    assertThatThrownBy(() -> service.createShortUrl(request))
        .isInstanceOf(CustomCodeTakenException.class);
  }

  @Test
  void createShortUrl_withoutCustomCode_generatesBase62CodeFromId() {
    var request = new ShortenUrlRequest("https://example.com", null, null);

    // First save: id gets assigned (simulates DB identity generation). Second save: persists
    // the final base62-derived short code.
    when(repository.save(any(ShortUrl.class)))
        .thenAnswer(
            inv -> {
              ShortUrl entity = inv.getArgument(0);
              if (entity.getId() == null) {
                entity.setId(125L); // base62("125") == "21"
              }
              return entity;
            });

    var response = service.createShortUrl(request);

    assertThat(response.shortCode()).isEqualTo("21");
  }

  @Test
  void createShortUrl_withExpiresInDays_setsExpiryInFuture() {
    var request = new ShortenUrlRequest("https://example.com", "expiring", 7);
    when(repository.existsByShortCode("expiring")).thenReturn(false);
    when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

    var response = service.createShortUrl(request);

    assertThat(response.expiresAt())
        .isCloseTo(Instant.now().plus(7, ChronoUnit.DAYS), org.assertj.core.api.Assertions.within(5, ChronoUnit.SECONDS));
  }

  @Test
  void resolve_activeNonExpiredCode_returnsEntity() {
    ShortUrl entity =
        ShortUrl.builder()
            .shortCode("abc123")
            .longUrl("https://example.com")
            .createdAt(Instant.now())
            .active(true)
            .build();
    when(repository.findByShortCodeAndActiveTrue("abc123")).thenReturn(Optional.of(entity));

    ShortUrl resolved = service.resolve("abc123");

    assertThat(resolved.getLongUrl()).isEqualTo("https://example.com");
  }

  @Test
  void resolve_missingCode_throwsNotFound() {
    when(repository.findByShortCodeAndActiveTrue("missing")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.resolve("missing")).isInstanceOf(UrlNotFoundException.class);
  }

  @Test
  void resolve_expiredCode_throwsExpired() {
    ShortUrl entity =
        ShortUrl.builder()
            .shortCode("old")
            .longUrl("https://example.com")
            .createdAt(Instant.now().minus(10, ChronoUnit.DAYS))
            .expiresAt(Instant.now().minus(1, ChronoUnit.DAYS))
            .active(true)
            .build();
    when(repository.findByShortCodeAndActiveTrue("old")).thenReturn(Optional.of(entity));

    assertThatThrownBy(() -> service.resolve("old")).isInstanceOf(UrlExpiredException.class);
  }

  @Test
  void deactivate_setsActiveFalseAndSaves() {
    ShortUrl entity =
        ShortUrl.builder().shortCode("abc").longUrl("https://example.com").active(true).build();
    when(repository.findByShortCode("abc")).thenReturn(Optional.of(entity));

    service.deactivate("abc");

    ArgumentCaptor<ShortUrl> captor = ArgumentCaptor.forClass(ShortUrl.class);
    verify(repository).save(captor.capture());
    assertThat(captor.getValue().isActive()).isFalse();
  }

  @Test
  void deactivate_missingCode_throwsNotFound() {
    when(repository.findByShortCode("missing")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.deactivate("missing")).isInstanceOf(UrlNotFoundException.class);
  }
}

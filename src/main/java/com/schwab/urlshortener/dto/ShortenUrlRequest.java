package com.schwab.urlshortener.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.URL;

/**
 * @param longUrl the destination URL to shorten (required, must be a valid http/https URL)
 * @param customCode optional caller-supplied code (3-16 alphanumeric chars); if omitted, a code
 *     is generated
 * @param expiresInDays optional TTL in days; if omitted, the link never expires
 */
public record ShortenUrlRequest(
    @NotBlank(message = "longUrl is required")
        @URL(message = "longUrl must be a valid http/https URL")
        String longUrl,
    @Pattern(regexp = "^[0-9A-Za-z]{3,16}$", message = "customCode must be 3-16 alphanumeric characters")
        String customCode,
    @Min(value = 1, message = "expiresInDays must be at least 1")
        @Max(value = 3650, message = "expiresInDays must be at most 3650")
        Integer expiresInDays) {}

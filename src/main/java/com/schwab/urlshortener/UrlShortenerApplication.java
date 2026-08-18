package com.schwab.urlshortener;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the URL Shortener service.
 *
 * <p>Enables:
 * <ul>
 *   <li>{@link EnableCaching} - Redis-backed cache-aside for redirect lookups</li>
 *   <li>{@link EnableAsync} - non-blocking click-event logging off the redirect hot path</li>
 *   <li>{@link EnableScheduling} - periodic cleanup of expired short URLs</li>
 * </ul>
 */
@SpringBootApplication
@EnableCaching
@EnableAsync
@EnableScheduling
public class UrlShortenerApplication {

    public static void main(String[] args) {
        SpringApplication.run(UrlShortenerApplication.class, args);
    }
}

package com.schwab.urlshortener.config;

import com.schwab.urlshortener.service.RateLimiterService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Applies a per-IP rate limit to the URL-creation endpoint only. The redirect endpoint is
 * deliberately NOT rate-limited here - it's a public, high-QPS path (that's the whole point of
 * a URL shortener) and limiting it would break legitimate traffic; abuse protection for
 * redirects is instead the job of the CDN/edge layer in a real deployment, out of scope for
 * this prototype.
 */
@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

  private final RateLimiterService rateLimiterService;

  private static final int LIMIT = 20;
  private static final Duration WINDOW = Duration.ofMinutes(1);
  private static final String PROTECTED_PATH = "/api/v1/urls";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {

    boolean isCreateCall =
        "POST".equalsIgnoreCase(request.getMethod())
            && PROTECTED_PATH.equals(request.getRequestURI());

    if (isCreateCall) {
      String clientIp = clientIp(request);
      String key = "ratelimit:shorten:" + clientIp;
      if (!rateLimiterService.tryAcquire(key, LIMIT, WINDOW)) {
        response.setStatus(429);
        response.setContentType("application/json");
        response.getWriter()
            .write(
                "{\"error\":\"Too Many Requests\",\"message\":\"Rate limit of "
                    + LIMIT
                    + " requests per minute exceeded\"}");
        return;
      }
    }
    chain.doFilter(request, response);
  }

  private String clientIp(HttpServletRequest request) {
    String forwardedFor = request.getHeader("X-Forwarded-For");
    if (forwardedFor != null && !forwardedFor.isBlank()) {
      return forwardedFor.split(",")[0].trim();
    }
    return request.getRemoteAddr();
  }
}

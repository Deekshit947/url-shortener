package com.schwab.urlshortener.service;

import java.time.Duration;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * Fixed-window rate limiter backed by Redis INCR + EXPIRE, executed atomically via a Lua script
 * so concurrent requests from the same client can't race past the limit (a plain
 * "GET then INCR" would have a check-then-act gap).
 *
 * <p>Fixed-window (not sliding-log/token-bucket) was chosen deliberately: it's O(1) memory per
 * key regardless of request rate, and the boundary-burst inaccuracy it's known for (up to 2x
 * the limit across a window edge) is an acceptable trade-off for a prototype rate limiter
 * protecting against abuse, not enforcing a hard billing quota. See docs/ARCHITECTURE.md.
 */
@Service
@RequiredArgsConstructor
public class RateLimiterService {

  private final StringRedisTemplate stringRedisTemplate;

  private static final String LUA_SCRIPT =
      "local current = redis.call('INCR', KEYS[1]) "
          + "if tonumber(current) == 1 then "
          + "  redis.call('EXPIRE', KEYS[1], ARGV[1]) "
          + "end "
          + "return current";

  private static final DefaultRedisScript<Long> SCRIPT =
      new DefaultRedisScript<>(LUA_SCRIPT, Long.class);

  /**
   * @param key identifies the caller being limited (e.g. "ratelimit:shorten:{ip}")
   * @param limit max requests allowed within the window
   * @param window the fixed window duration
   * @return true if this request is allowed, false if the limit was exceeded
   */
  public boolean tryAcquire(String key, int limit, Duration window) {
    Long count =
        stringRedisTemplate.execute(
            SCRIPT, List.of(key), String.valueOf(window.toSeconds()));
    return count != null && count <= limit;
  }
}

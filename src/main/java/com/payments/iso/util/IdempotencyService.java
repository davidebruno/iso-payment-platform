package com.payments.iso.util;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Redis-backed idempotency guard.
 *
 * <p>Stores a key for each processed payment initiation request with a 24-hour
 * TTL.  On replay, the caller receives the original response without
 * re-processing.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IdempotencyService {

    private static final Duration DEFAULT_TTL = Duration.ofHours(24);

    private final StringRedisTemplate redisTemplate;

    /**
     * Returns {@code true} if the key has already been processed.
     */
    public boolean isDuplicate(String key) {
        Boolean exists = redisTemplate.hasKey(key);
        return Boolean.TRUE.equals(exists);
    }

    /**
     * Marks the key as processed with the associated value (e.g. payment UUID).
     */
    public void markProcessed(String key, String value) {
        redisTemplate.opsForValue().set(key, value, DEFAULT_TTL);
        log.debug("Idempotency key registered: key={}, ttl={}", key, DEFAULT_TTL);
    }

    /**
     * Retrieves the stored value for the key (e.g. to look up original response).
     */
    public String getValue(String key) {
        return redisTemplate.opsForValue().get(key);
    }

    /**
     * Rate-limit check: increments a counter for {@code windowKey} within the
     * given TTL and returns {@code true} if the count exceeds {@code limit}.
     */
    public boolean isRateLimitExceeded(String windowKey, long limit, Duration window) {
        Long count = redisTemplate.opsForValue().increment(windowKey);
        if (count != null && count == 1) {
            redisTemplate.expire(windowKey, window);
        }
        boolean exceeded = count != null && count > limit;
        if (exceeded) {
            log.warn("Rate limit exceeded for key={}, count={}, limit={}", windowKey, count, limit);
        }
        return exceeded;
    }
}

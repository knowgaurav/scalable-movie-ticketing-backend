package com.gaurav.ticketing.ratelimit;

import java.time.Duration;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class AtomicWindowLimiter {

    private static final String KEY_PREFIX = "ticketing:ratelimit:v2:";

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> WINDOW_SCRIPT = new DefaultRedisScript<>("""
            local limit = tonumber(ARGV[1])
            local windowMs = tonumber(ARGV[2])
            local count = redis.call('GET', KEYS[1])
            if not count then
                redis.call('SET', KEYS[1], '1', 'PX', windowMs)
                return {1, limit - 1, windowMs}
            end
            local current = tonumber(count)
            local pttl = redis.call('PTTL', KEYS[1])
            if pttl < 0 then
                pttl = windowMs
            end
            if current >= limit then
                return {0, 0, pttl}
            end
            local nextCount = redis.call('INCR', KEYS[1])
            local remaining = limit - nextCount
            if remaining < 0 then
                remaining = 0
            end
            return {1, remaining, pttl}
            """, List.class);

    private final StringRedisTemplate stringRedisTemplate;

    public AtomicWindowLimiter(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public RateLimitDecision check(String scopedBucket, int limit, Duration window) {
        if (scopedBucket == null || scopedBucket.isBlank() || scopedBucket.length() > 256) {
            throw new IllegalArgumentException("A bounded, server-scoped bucket is required");
        }
        if (limit < 1 || window == null || window.compareTo(Duration.ofMillis(1)) < 0
                || window.compareTo(Duration.ofDays(1)) > 0) {
            throw new IllegalArgumentException("Use a positive limit and a 1ms to 1 day window");
        }

        List<?> result = stringRedisTemplate.execute(
                WINDOW_SCRIPT,
                List.of(KEY_PREFIX + scopedBucket),
                Integer.toString(limit),
                Long.toString(window.toMillis())
        );
        if (result == null || result.size() < 3) {
            throw new IllegalStateException("Missing rate-limit result from Redis");
        }

        boolean allowed = ((Number) result.get(0)).longValue() == 1L;
        long remaining = ((Number) result.get(1)).longValue();
        long retryAfterMs = ((Number) result.get(2)).longValue();
        long retryAfterSeconds = Math.max(1L, (retryAfterMs + 999L) / 1000L);
        return new RateLimitDecision(allowed, limit, remaining, retryAfterSeconds);
    }

    public record RateLimitDecision(
            boolean allowed,
            int limit,
            long remaining,
            long retryAfterSeconds
    ) {
    }
}

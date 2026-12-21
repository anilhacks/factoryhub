package com.efactory.hub.iam.internal;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Fixed-window request counters in Redis, shared by every API instance. */
@Component
public class RateLimiter {

    private final StringRedisTemplate redis;

    RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Counts one request under {@code key}; false once {@code limit} requests were made in the window. */
    public boolean tryAcquire(String key, int limit, Duration window) {
        String redisKey = "iam:rate:" + key;
        Long count = redis.opsForValue().increment(redisKey);
        if (count != null && count == 1) {
            redis.expire(redisKey, window);
        }
        return count != null && count <= limit;
    }
}

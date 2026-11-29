package com.pulsein.attendance;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class CheckInRateLimiter {

    private final StringRedisTemplate redis;
    private final int limit;
    private final Duration window;

    public CheckInRateLimiter(StringRedisTemplate redis,
                              @Value("${app.attendance.check-in-limit}") int limit,
                              @Value("${app.attendance.check-in-window-seconds}") int windowSeconds) {
        this.redis = redis;
        this.limit = limit;
        this.window = Duration.ofSeconds(windowSeconds);
    }

    public boolean tryAcquire(Long userId) {
        String key = "ratelimit:" + userId;
        Long count = redis.opsForValue().increment(key);
        if (count == null) {
            return true;
        }
        if (count == 1L) {
            redis.expire(key, window);
        } else if (count > limit) {
            Long ttl = redis.getExpire(key);
            if (ttl != null && ttl < 0) {
                redis.expire(key, window);
            }
            return false;
        }
        return true;
    }
}

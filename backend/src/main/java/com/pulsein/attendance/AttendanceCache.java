package com.pulsein.attendance;

import java.time.Duration;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class AttendanceCache {

    private static final Duration TTL = Duration.ofHours(12);

    private final StringRedisTemplate redis;

    public AttendanceCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    static String attendedKey(Long sessionId) {
        return "session:" + sessionId + ":attended";
    }

    static String versionKey(Long sessionId) {
        return "session:" + sessionId + ":version";
    }

    public Long markIfAbsent(Long sessionId, Long userId, long submittedAtMillis) {
        String key = attendedKey(sessionId);
        HashOperations<String, String, String> hash = redis.opsForHash();
        if (Boolean.TRUE.equals(hash.putIfAbsent(key, String.valueOf(userId), String.valueOf(submittedAtMillis)))) {
            redis.expire(key, TTL);
            return null;
        }
        String existing = hash.get(key, String.valueOf(userId));
        return existing == null ? 0L : Long.parseLong(existing);
    }

    public void put(Long sessionId, Long userId, long submittedAtMillis) {
        String key = attendedKey(sessionId);
        HashOperations<String, String, String> hash = redis.opsForHash();
        hash.put(key, String.valueOf(userId), String.valueOf(submittedAtMillis));
        redis.expire(key, TTL);
    }

    public void remove(Long sessionId, Long userId) {
        redis.opsForHash().delete(attendedKey(sessionId), String.valueOf(userId));
    }

    public void bump(Long sessionId) {
        String key = versionKey(sessionId);
        redis.opsForValue().increment(key);
        redis.expire(key, TTL);
    }

    public long version(Long sessionId) {
        String v = redis.opsForValue().get(versionKey(sessionId));
        return v == null ? 0L : Long.parseLong(v);
    }
}

package com.pulsein.attendance;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class AttendanceStream {

    public static final String KEY = "stream:attendance";
    public static final String GROUP = "savers";

    private final StringRedisTemplate redis;

    public AttendanceStream(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void publish(CheckInEvent event) {
        redis.opsForStream().add(KEY, event.toMap());
    }

    public long length() {
        Long size = redis.opsForStream().size(KEY);
        return size == null ? 0L : size;
    }
}

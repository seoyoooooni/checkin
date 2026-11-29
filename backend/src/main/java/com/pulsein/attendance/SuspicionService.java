package com.pulsein.attendance;

import com.pulsein.common.CidrMatcher;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class SuspicionService {

    public enum Reason {
        OFF_CAMPUS(40),
        SHARED_DEVICE(50),
        IP_BURST(30),
        BAD_TOKENS(30);

        private final int score;

        Reason(int score) {
            this.score = score;
        }

        public int score() {
            return score;
        }
    }

    public record Assessment(int score, List<Reason> reasons, boolean suspicious) {

        public String reasonText() {
            return reasons.isEmpty() ? null : String.join(",", reasons.stream().map(Enum::name).toList());
        }
    }

    private static final Duration DEVICE_WINDOW = Duration.ofHours(1);
    private static final Duration IP_WINDOW = Duration.ofMinutes(1);
    private static final Duration BAD_TOKEN_WINDOW = Duration.ofMinutes(10);

    private final StringRedisTemplate redis;
    private final CidrMatcher campus;
    private final int threshold;
    private final int sameIpLimit;
    private final int badTokenLimit;

    public SuspicionService(StringRedisTemplate redis,
                            @Value("${app.suspicion.threshold}") int threshold,
                            @Value("${app.suspicion.campus-cidrs}") String campusCidrs,
                            @Value("${app.suspicion.same-ip-limit}") int sameIpLimit,
                            @Value("${app.suspicion.bad-token-limit}") int badTokenLimit) {
        this.redis = redis;
        this.campus = CidrMatcher.parse(campusCidrs);
        this.threshold = threshold;
        this.sameIpLimit = sameIpLimit;
        this.badTokenLimit = badTokenLimit;
    }

    public Assessment assess(Long userId, Long sessionId, String deviceHash, String ip, String ipHash) {
        List<Reason> reasons = new ArrayList<>();
        if (!campus.isEmpty() && ip != null && !campus.matches(ip)) {
            reasons.add(Reason.OFF_CAMPUS);
        }
        if (deviceHash != null && countDeviceUsers(deviceHash, userId) > 1) {
            reasons.add(Reason.SHARED_DEVICE);
        }
        if (sameIpLimit > 0 && ipHash != null && countIp(sessionId, ipHash) > sameIpLimit) {
            reasons.add(Reason.IP_BURST);
        }
        if (badTokenLimit > 0 && badTokens(userId) >= badTokenLimit) {
            reasons.add(Reason.BAD_TOKENS);
        }
        int score = reasons.stream().mapToInt(Reason::score).sum();
        return new Assessment(score, List.copyOf(reasons), score >= threshold);
    }

    public void recordBadToken(Long userId) {
        if (badTokenLimit <= 0) {
            return;
        }
        String key = "badtoken:" + userId;
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redis.expire(key, BAD_TOKEN_WINDOW);
        }
    }

    private long countDeviceUsers(String deviceHash, Long userId) {
        String key = "device:" + deviceHash + ":users";
        redis.opsForSet().add(key, String.valueOf(userId));
        redis.expire(key, DEVICE_WINDOW);
        Long size = redis.opsForSet().size(key);
        return size == null ? 0 : size;
    }

    private long countIp(Long sessionId, String ipHash) {
        String key = "ip:" + sessionId + ":" + ipHash;
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redis.expire(key, IP_WINDOW);
        }
        return count == null ? 0 : count;
    }

    private long badTokens(Long userId) {
        String v = redis.opsForValue().get("badtoken:" + userId);
        return v == null ? 0 : Long.parseLong(v);
    }
}

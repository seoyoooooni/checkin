package com.pulsein.attendance;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.attendance.write-mode", havingValue = "async", matchIfMissing = true)
public class AttendanceSaveWorker {

    private static final Logger log = LoggerFactory.getLogger(AttendanceSaveWorker.class);
    private static final int MAX_ROUNDS = 20;

    private final StringRedisTemplate redis;
    private final AttendanceRecordWriter writer;
    private final AttendanceCache cache;
    private final int batchSize;
    private final String consumerName;
    private volatile boolean groupReady;
    private boolean recovering = true;

    public AttendanceSaveWorker(StringRedisTemplate redis, AttendanceRecordWriter writer, AttendanceCache cache,
                                AttendanceStream stream, MeterRegistry meters,
                                @Value("${app.attendance.worker-batch-size}") int batchSize,
                                @Value("${app.attendance.worker-name}") String consumerName) {
        this.redis = redis;
        this.writer = writer;
        this.cache = cache;
        this.batchSize = batchSize;
        this.consumerName = consumerName;
        Gauge.builder("attendance.stream.length", stream, s -> {
            try {
                return s.length();
            } catch (DataAccessException e) {
                return Double.NaN;
            }
        }).register(meters);
    }

    @Scheduled(fixedDelay = 200)
    public void drain() {
        try {
            if (!ensureGroup()) {
                return;
            }
            StreamOperations<String, String, String> ops = redis.opsForStream();
            for (int round = 0; round < MAX_ROUNDS; round++) {
                ReadOffset offset = recovering ? ReadOffset.from("0") : ReadOffset.lastConsumed();
                List<MapRecord<String, String, String>> batch = ops.read(
                        Consumer.from(AttendanceStream.GROUP, consumerName),
                        StreamReadOptions.empty().count(batchSize),
                        StreamOffset.create(AttendanceStream.KEY, offset));
                if (batch == null || batch.isEmpty()) {
                    if (recovering) {
                        recovering = false;
                        continue;
                    }
                    return;
                }
                save(batch);
                RecordId[] ids = batch.stream().map(MapRecord::getId).toArray(RecordId[]::new);
                ops.acknowledge(AttendanceStream.KEY, AttendanceStream.GROUP, ids);
                ops.delete(AttendanceStream.KEY, ids);
                if (!recovering && batch.size() < batchSize) {
                    return;
                }
            }
        } catch (DataAccessException e) {
            recovering = true;
            log.warn("출석 저장 워커 실패, 다음 주기에 다시 시도해요: {}", e.getMessage());
        }
    }

    private void save(List<MapRecord<String, String, String>> batch) {
        List<CheckInEvent> events = new ArrayList<>(batch.size());
        for (MapRecord<String, String, String> record : batch) {
            try {
                events.add(CheckInEvent.fromMap(record.getValue()));
            } catch (RuntimeException e) {
                log.warn("읽을 수 없는 출석 이벤트를 건너뛰어요: {}", record.getId());
            }
        }
        if (events.isEmpty()) {
            return;
        }
        writer.saveAll(events);
        Set<Long> sessionIds = new LinkedHashSet<>();
        events.forEach(e -> sessionIds.add(e.sessionId()));
        sessionIds.forEach(cache::bump);
    }

    private boolean ensureGroup() {
        if (groupReady) {
            return true;
        }
        try {
            redis.execute((RedisCallback<String>) c -> c.streamCommands().xGroupCreate(
                    AttendanceStream.KEY.getBytes(StandardCharsets.UTF_8), AttendanceStream.GROUP,
                    ReadOffset.from("0"), true));
        } catch (DataAccessException e) {
            String message = e.getMessage() + " " + e.getMostSpecificCause().getMessage();
            if (!message.contains("BUSYGROUP")) {
                log.warn("출석 스트림 그룹을 만들지 못했어요: {}", e.getMessage());
                return false;
            }
        }
        groupReady = true;
        return true;
    }
}

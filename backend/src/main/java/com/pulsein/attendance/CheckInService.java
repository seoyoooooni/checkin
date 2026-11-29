package com.pulsein.attendance;

import com.pulsein.common.ApiException;
import com.pulsein.common.Hashing;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.AttendanceSession;
import com.pulsein.session.OpenSessionCache;
import com.pulsein.session.SessionRepository;
import com.pulsein.session.SessionStatus;
import com.pulsein.token.TokenService;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class CheckInService {

    private static final int EXPIRED_LOOKBACK_SLOTS = 12;
    private static final Duration CLOSED_LOOKBACK = Duration.ofMinutes(10);

    private final CheckInRateLimiter rateLimiter;
    private final DeviceRepository devices;
    private final EnrollmentRepository enrollments;
    private final SessionRepository sessions;
    private final OpenSessionCache openSessions;
    private final AttendanceRecordRepository records;
    private final AttendanceRecordWriter writer;
    private final AttendanceCache cache;
    private final AttendanceStream stream;
    private final SuspicionService suspicion;
    private final TokenService tokenService;
    private final MeterRegistry meters;
    private final boolean async;

    public CheckInService(CheckInRateLimiter rateLimiter, DeviceRepository devices,
                          EnrollmentRepository enrollments, SessionRepository sessions, OpenSessionCache openSessions,
                          AttendanceRecordRepository records, AttendanceRecordWriter writer, AttendanceCache cache,
                          AttendanceStream stream, SuspicionService suspicion, TokenService tokenService,
                          MeterRegistry meters,
                          @Value("${app.attendance.write-mode}") String writeMode) {
        this.rateLimiter = rateLimiter;
        this.devices = devices;
        this.enrollments = enrollments;
        this.sessions = sessions;
        this.openSessions = openSessions;
        this.records = records;
        this.writer = writer;
        this.cache = cache;
        this.stream = stream;
        this.suspicion = suspicion;
        this.tokenService = tokenService;
        this.meters = meters;
        this.async = !"sync".equalsIgnoreCase(writeMode);
    }

    public record Result(CheckInCode code, String courseName, Instant submittedAt) {

        static Result of(CheckInCode code) {
            return new Result(code, null, null);
        }
    }

    public Result checkIn(Long userId, String token, String deviceId, String ip) {
        if (!rateLimiter.tryAcquire(userId)) {
            meters.counter("attendance.checkin", "code", "RATE_LIMITED").increment();
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "잠시 후 다시 시도해주세요");
        }
        Result result = evaluate(userId, token, deviceId, ip);
        meters.counter("attendance.checkin", "code", result.code().name()).increment();
        return result;
    }

    private Result evaluate(Long userId, String token, String deviceId, String ip) {
        if (deviceId == null || deviceId.isBlank()) {
            return Result.of(CheckInCode.UNREGISTERED_DEVICE);
        }
        Optional<Device> device = resolveDevice(userId, Hashing.sha256(deviceId));
        if (device.isEmpty()) {
            return Result.of(CheckInCode.UNREGISTERED_DEVICE);
        }
        if (!TokenService.isWellFormed(token)) {
            suspicion.recordBadToken(userId);
            return Result.of(CheckInCode.INVALID_TOKEN);
        }

        long now = System.currentTimeMillis();
        Set<Long> myCourseIds = Set.copyOf(enrollments.findCourseIdsByUserId(userId));
        List<AttendanceSession> myOpen = openSessions.all().stream()
                .filter(s -> myCourseIds.contains(s.getCourseId()))
                .toList();

        for (AttendanceSession session : myOpen) {
            long current = tokenService.slotOf(session, now);
            for (long slot = current; slot >= current - 1; slot--) {
                if (tokenService.matches(session, token, slot)) {
                    return record(session, userId, device.get(), slot, ip);
                }
            }
        }
        suspicion.recordBadToken(userId);
        for (AttendanceSession session : myOpen) {
            if (matchesAny(session, token, tokenService.slotOf(session, now) - 2, EXPIRED_LOOKBACK_SLOTS)) {
                return Result.of(CheckInCode.TOKEN_EXPIRED);
            }
        }
        if (matchesRecentlyClosed(myCourseIds, token)) {
            return Result.of(CheckInCode.SESSION_CLOSED);
        }
        if (matchesOtherOpen(myCourseIds, token, now)) {
            return Result.of(CheckInCode.NOT_ENROLLED);
        }
        return Result.of(CheckInCode.INVALID_TOKEN);
    }

    private Optional<Device> resolveDevice(Long userId, String hash) {
        Optional<Device> existing = devices.findByUserId(userId);
        if (existing.isPresent()) {
            return existing.filter(d -> d.matches(hash));
        }
        try {
            return Optional.of(devices.saveAndFlush(new Device(userId, hash)));
        } catch (DataIntegrityViolationException e) {
            return devices.findByUserId(userId).filter(d -> d.matches(hash));
        }
    }

    private Result record(AttendanceSession session, Long userId, Device device, long slot, String ip) {
        Instant submittedAt = Instant.now();
        AttendanceStatus onTime = session.isLateAt(submittedAt) ? AttendanceStatus.LATE : AttendanceStatus.PRESENT;
        String courseName = openSessions.courseName(session.getCourseId());

        if (async) {
            Long existing = cache.markIfAbsent(session.getId(), userId, submittedAt.toEpochMilli());
            if (existing != null) {
                return new Result(CheckInCode.DUPLICATE, courseName,
                        existing == 0L ? null : Instant.ofEpochMilli(existing));
            }
        }

        String ipHash = ip == null ? null : Hashing.sha256(ip);
        SuspicionService.Assessment assessment = suspicion.assess(userId, session.getId(), device.getDeviceHash(), ip,
                ipHash);
        AttendanceStatus stored = assessment.suspicious() ? AttendanceStatus.SUSPICIOUS : onTime;
        CheckInEvent event = new CheckInEvent(session.getId(), userId, device.getId(), slot, ipHash, stored,
                submittedAt.toEpochMilli(), assessment.score(), assessment.reasonText());

        if (async) {
            try {
                stream.publish(event);
            } catch (RuntimeException e) {
                cache.remove(session.getId(), userId);
                throw e;
            }
        } else if (writer.save(event)) {
            cache.bump(session.getId());
        } else {
            Instant first = records.findBySessionIdAndUserId(session.getId(), userId)
                    .map(AttendanceRecord::getSubmittedAt)
                    .orElse(null);
            return new Result(CheckInCode.DUPLICATE, courseName, first);
        }
        return new Result(CheckInCode.valueOf(onTime.name()), courseName, submittedAt);
    }

    private boolean matchesAny(AttendanceSession session, String token, long fromSlot, int count) {
        for (long slot = fromSlot; slot > fromSlot - count; slot--) {
            if (tokenService.matches(session, token, slot)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesRecentlyClosed(Set<Long> myCourseIds, String token) {
        if (myCourseIds.isEmpty()) {
            return false;
        }
        Instant since = Instant.now().minus(CLOSED_LOOKBACK);
        for (AttendanceSession session : sessions.findByStatusAndCourseIdInAndEndedAtAfter(
                SessionStatus.CLOSED, myCourseIds, since)) {
            long lastSlot = tokenService.slotOf(session, session.getEndedAt().toEpochMilli());
            if (matchesAny(session, token, lastSlot, EXPIRED_LOOKBACK_SLOTS)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesOtherOpen(Set<Long> myCourseIds, String token, long now) {
        for (AttendanceSession session : openSessions.all()) {
            if (myCourseIds.contains(session.getCourseId())) {
                continue;
            }
            long current = tokenService.slotOf(session, now);
            if (tokenService.matches(session, token, current) || tokenService.matches(session, token, current - 1)) {
                return true;
            }
        }
        return false;
    }
}

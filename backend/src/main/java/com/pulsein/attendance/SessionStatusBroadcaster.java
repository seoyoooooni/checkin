package com.pulsein.attendance;

import com.pulsein.session.AttendanceSession;
import com.pulsein.session.OpenSessionCache;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SessionStatusBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(SessionStatusBroadcaster.class);
    private static final long HEARTBEAT_MS = 10_000;

    private final OpenSessionCache openSessions;
    private final AttendanceCache cache;
    private final RecordService recordService;
    private final ManualRequestService manualRequests;
    private final SimpMessagingTemplate messaging;
    private final Map<Long, Sent> sent = new ConcurrentHashMap<>();

    public SessionStatusBroadcaster(OpenSessionCache openSessions, AttendanceCache cache, RecordService recordService,
                                    ManualRequestService manualRequests, SimpMessagingTemplate messaging) {
        this.openSessions = openSessions;
        this.cache = cache;
        this.recordService = recordService;
        this.manualRequests = manualRequests;
        this.messaging = messaging;
    }

    private record Sent(long version, long at) {
    }

    public record StatusMessage(long version, long present, long late, long suspicious, long absent, long total,
                                long pendingRequests) {
    }

    public static String destination(Long sessionId) {
        return "/topic/sessions/" + sessionId + "/status";
    }

    @Scheduled(fixedRate = 1000)
    public void broadcast() {
        List<AttendanceSession> open = openSessions.all();
        Set<Long> ids = new HashSet<>();
        long now = System.currentTimeMillis();
        for (AttendanceSession session : open) {
            ids.add(session.getId());
            try {
                long version = cache.version(session.getId());
                Sent last = sent.get(session.getId());
                if (last != null && last.version() == version && now - last.at() < HEARTBEAT_MS) {
                    continue;
                }
                AttendanceCounts c = recordService.counts(session);
                messaging.convertAndSend(destination(session.getId()), new StatusMessage(version, c.present(),
                        c.late(), c.suspicious(), c.absent(), c.total(), manualRequests.pendingCount(session.getId())));
                sent.put(session.getId(), new Sent(version, now));
            } catch (DataAccessException e) {
                log.warn("출석 현황을 보내지 못했어요: {}", e.getMessage());
            }
        }
        sent.keySet().retainAll(ids);
    }
}

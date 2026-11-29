package com.pulsein.attendance;

import com.pulsein.auth.AuthUser;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ManualRequestController {

    private final ManualRequestService service;

    public ManualRequestController(ManualRequestService service) {
        this.service = service;
    }

    public record CreateRequest(String reason) {
    }

    public record DecideRequest(String decision) {
    }

    @GetMapping("/api/me/open-sessions")
    public List<ManualRequestService.OpenSessionDto> openSessions(@AuthenticationPrincipal AuthUser user) {
        return service.openSessionsFor(user.id());
    }

    @PostMapping("/api/sessions/{sessionId}/manual-requests")
    public ManualRequestService.RequestDto create(@PathVariable Long sessionId,
                                                  @RequestBody(required = false) CreateRequest body,
                                                  @AuthenticationPrincipal AuthUser user) {
        String reason = body == null || body.reason() == null || body.reason().isBlank()
                ? null
                : body.reason().trim().substring(0, Math.min(200, body.reason().trim().length()));
        return service.request(user.id(), sessionId, reason);
    }

    @GetMapping("/api/sessions/{sessionId}/manual-requests")
    public List<ManualRequestService.RequestDto> forSession(@PathVariable Long sessionId,
                                                            @AuthenticationPrincipal AuthUser user) {
        return service.pendingForSession(sessionId, user);
    }

    @GetMapping("/api/courses/{courseId}/manual-requests")
    public List<ManualRequestService.RequestDto> forCourse(@PathVariable Long courseId,
                                                           @AuthenticationPrincipal AuthUser user) {
        return service.pendingForCourse(courseId, user);
    }

    @PutMapping("/api/manual-requests/{requestId}")
    public ResponseEntity<Void> decide(@PathVariable Long requestId, @RequestBody DecideRequest body,
                                       @AuthenticationPrincipal AuthUser user) {
        service.decide(requestId, body.decision(), user);
        return ResponseEntity.noContent().build();
    }
}

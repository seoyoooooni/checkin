package com.pulsein.attendance;

import com.pulsein.auth.AuthUser;
import com.pulsein.common.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RecordController {

    private final RecordService recordService;
    private final AttendanceExportService exportService;

    public RecordController(RecordService recordService, AttendanceExportService exportService) {
        this.recordService = recordService;
        this.exportService = exportService;
    }

    public record MarkRequest(String status, String reason) {
    }

    @GetMapping("/api/sessions/{sessionId}/records")
    public List<RecordDto> roster(@PathVariable Long sessionId, @AuthenticationPrincipal AuthUser user) {
        return recordService.roster(sessionId, user);
    }

    @PutMapping("/api/sessions/{sessionId}/records/{userId}")
    public ResponseEntity<Void> mark(@PathVariable Long sessionId, @PathVariable Long userId,
                                     @RequestBody MarkRequest request, @AuthenticationPrincipal AuthUser user) {
        recordService.mark(sessionId, userId, parseStatus(request.status()), user, trim(request.reason()));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/courses/{courseId}/sessions")
    public List<RecordService.SessionSummary> history(@PathVariable Long courseId,
                                                      @AuthenticationPrincipal AuthUser user) {
        return recordService.history(courseId, user);
    }

    @GetMapping("/api/me/attendance")
    public List<RecordService.MyAttendanceDto> myAttendance(@AuthenticationPrincipal AuthUser user) {
        return recordService.myAttendance(user.id());
    }

    @GetMapping("/api/courses/{courseId}/export")
    public ResponseEntity<byte[]> export(@PathVariable Long courseId, @AuthenticationPrincipal AuthUser user) {
        AttendanceExportService.CsvFile file = exportService.export(courseId, user);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.filename(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(file.content());
    }

    static AttendanceStatus parseStatus(String value) {
        try {
            return AttendanceStatus.valueOf(String.valueOf(value));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("출석 상태가 올바르지 않아요");
        }
    }

    private static String trim(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String r = reason.trim();
        return r.length() > 200 ? r.substring(0, 200) : r;
    }
}

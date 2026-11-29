package com.pulsein.admin;

import com.pulsein.attendance.DeviceChangeService;
import com.pulsein.auth.AuthUser;
import com.pulsein.common.ApiException;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final int MAX_CSV = 1_000_000;

    private final AdminService adminService;
    private final DeviceChangeService deviceChangeService;

    public AdminController(AdminService adminService, DeviceChangeService deviceChangeService) {
        this.adminService = adminService;
        this.deviceChangeService = deviceChangeService;
    }

    public record ImportRequest(String csv) {
    }

    public record DecideRequest(boolean approve) {
    }

    @GetMapping("/device-requests")
    public List<DeviceChangeService.PendingDto> deviceRequests() {
        return deviceChangeService.pending();
    }

    @PutMapping("/device-requests/{requestId}")
    public ResponseEntity<Void> decide(@PathVariable Long requestId, @RequestBody DecideRequest body,
                                       @AuthenticationPrincipal AuthUser user) {
        deviceChangeService.decide(requestId, body.approve(), user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/import/{type}")
    public AdminService.ImportResult importCsv(@PathVariable String type, @RequestBody ImportRequest body) {
        String csv = body.csv();
        if (csv == null || csv.isBlank()) {
            throw ApiException.badRequest("CSV 내용을 넣어주세요");
        }
        if (csv.length() > MAX_CSV) {
            throw ApiException.badRequest("한 번에 1MB까지 넣을 수 있어요");
        }
        return switch (type) {
            case "users" -> adminService.importUsers(csv);
            case "courses" -> adminService.importCourses(csv);
            case "enrollments" -> adminService.importEnrollments(csv);
            default -> throw ApiException.notFound("지원하지 않는 등록 종류예요");
        };
    }

    @GetMapping("/stats")
    public List<AdminService.CourseStat> stats() {
        return adminService.stats();
    }
}

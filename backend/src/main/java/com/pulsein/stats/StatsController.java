package com.pulsein.stats;

import com.pulsein.auth.AuthUser;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatsController {

    private final CourseStatsService statsService;

    public StatsController(CourseStatsService statsService) {
        this.statsService = statsService;
    }

    public record PolicyRequest(Integer failAbsences, Integer latesPerAbsence) {
    }

    @GetMapping("/api/courses/{courseId}/stats")
    public CourseStatsService.CourseStats stats(@PathVariable Long courseId, @AuthenticationPrincipal AuthUser user) {
        return statsService.courseStats(courseId, user);
    }

    @PutMapping("/api/courses/{courseId}/policy")
    public AttendancePolicy updatePolicy(@PathVariable Long courseId, @RequestBody PolicyRequest request,
                                         @AuthenticationPrincipal AuthUser user) {
        return statsService.updatePolicy(courseId, request.failAbsences(), request.latesPerAbsence(), user);
    }

    @GetMapping("/api/me/standings")
    public List<CourseStatsService.MyStanding> myStandings(@AuthenticationPrincipal AuthUser user) {
        return statsService.myStandings(user.id());
    }
}

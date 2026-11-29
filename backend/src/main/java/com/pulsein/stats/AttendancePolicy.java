package com.pulsein.stats;

import com.pulsein.common.ApiException;
import com.pulsein.course.Course;

public record AttendancePolicy(int failAbsences, int latesPerAbsence) {

    public static final int MAX_FAIL_ABSENCES = 30;
    public static final int MAX_LATES_PER_ABSENCE = 10;

    public enum Risk {
        SAFE,
        WARNING,
        FAIL
    }

    public static AttendancePolicy of(Course course) {
        return new AttendancePolicy(course.getFailAbsences(), course.getLatesPerAbsence());
    }

    public static AttendancePolicy validated(Integer failAbsences, Integer latesPerAbsence) {
        if (failAbsences == null || failAbsences < 1 || failAbsences > MAX_FAIL_ABSENCES) {
            throw ApiException.badRequest("F 기준 결석 횟수는 1~" + MAX_FAIL_ABSENCES + "회 사이로 정해주세요");
        }
        if (latesPerAbsence == null || latesPerAbsence < 0 || latesPerAbsence > MAX_LATES_PER_ABSENCE) {
            throw ApiException.badRequest("지각 환산은 0~" + MAX_LATES_PER_ABSENCE + "회 사이로 정해주세요 (0은 환산 안 함)");
        }
        return new AttendancePolicy(failAbsences, latesPerAbsence);
    }

    public int effectiveAbsences(int absent, int late) {
        return absent + (latesPerAbsence == 0 ? 0 : late / latesPerAbsence);
    }

    public int remaining(int effectiveAbsences) {
        return Math.max(0, failAbsences - effectiveAbsences);
    }

    public Risk riskOf(int effectiveAbsences) {
        int left = failAbsences - effectiveAbsences;
        if (left <= 0) {
            return Risk.FAIL;
        }
        return left == 1 ? Risk.WARNING : Risk.SAFE;
    }
}

package com.pulsein.stats;

import com.pulsein.attendance.AttendanceStatus;
import java.util.Collection;

public record Standing(int present, int late, int absent, int suspicious, int sessions, int rate,
                       int effectiveAbsences, int remaining, AttendancePolicy.Risk risk) {

    public static Standing of(Collection<AttendanceStatus> statuses, AttendancePolicy policy) {
        int present = 0;
        int late = 0;
        int absent = 0;
        int suspicious = 0;
        for (AttendanceStatus s : statuses) {
            switch (s) {
                case PRESENT -> present++;
                case LATE -> late++;
                case ABSENT -> absent++;
                case SUSPICIOUS -> suspicious++;
            }
        }
        int sessions = statuses.size();
        int rate = sessions == 0 ? 100 : Math.round((present + late) * 100f / sessions);
        int effective = policy.effectiveAbsences(absent, late);
        return new Standing(present, late, absent, suspicious, sessions, rate, effective,
                policy.remaining(effective), policy.riskOf(effective));
    }
}

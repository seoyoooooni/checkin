package com.pulsein.attendance;

import java.util.Collection;

public record AttendanceCounts(long present, long late, long suspicious, long absent, long total) {

    public static AttendanceCounts of(Collection<? extends AttendanceRecordRepository.StatusCount> counts,
                                      long enrolled) {
        long present = 0;
        long late = 0;
        long suspicious = 0;
        for (AttendanceRecordRepository.StatusCount c : counts) {
            switch (c.getStatus()) {
                case PRESENT -> present += c.getTotal();
                case LATE -> late += c.getTotal();
                case SUSPICIOUS -> suspicious += c.getTotal();
                case ABSENT -> {
                }
            }
        }
        long absent = Math.max(0, enrolled - present - late - suspicious);
        return new AttendanceCounts(present, late, suspicious, absent, enrolled);
    }
}

package com.pulsein.attendance;

import java.time.Instant;
import java.util.List;

public record RecordDto(
        String userId,
        String studentNumber,
        String name,
        String status,
        Instant submittedAt,
        boolean manual,
        int suspicionScore,
        List<String> suspicionReasons) {

    static List<String> reasonsOf(String text) {
        return text == null || text.isBlank() ? List.of() : List.of(text.split(","));
    }
}

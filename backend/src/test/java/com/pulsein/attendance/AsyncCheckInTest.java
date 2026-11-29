package com.pulsein.attendance;

import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.attendance.write-mode=async")
class AsyncCheckInTest extends CheckInScenarios {
}

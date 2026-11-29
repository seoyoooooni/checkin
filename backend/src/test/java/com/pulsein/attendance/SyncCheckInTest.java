package com.pulsein.attendance;

import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.attendance.write-mode=sync")
class SyncCheckInTest extends CheckInScenarios {
}

package com.pulsein.attendance;

import com.pulsein.auth.AuthUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DeviceController {

    private final DeviceChangeService deviceChangeService;

    public DeviceController(DeviceChangeService deviceChangeService) {
        this.deviceChangeService = deviceChangeService;
    }

    public record ChangeRequest(String deviceId) {
    }

    @PostMapping("/api/me/device-change")
    public DeviceChangeService.RequestResult request(@RequestBody ChangeRequest body,
                                                     @AuthenticationPrincipal AuthUser user) {
        return deviceChangeService.request(user, body.deviceId());
    }
}

package com.pulsein.push;

import com.pulsein.auth.AuthUser;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PushController {

    private static final PushMessage TEST_MESSAGE =
            new PushMessage("PulseIn 알림이 켜졌어요", "출석이 시작되면 이렇게 알려드릴게요", "/", "test");

    private final PushService pushService;
    private final VapidKeys vapid;

    public PushController(PushService pushService, VapidKeys vapid) {
        this.pushService = pushService;
        this.vapid = vapid;
    }

    public record SubscribeRequest(String endpoint, Keys keys) {

        public record Keys(String p256dh, String auth) {
        }
    }

    public record UnsubscribeRequest(String endpoint) {
    }

    @GetMapping("/api/me/push")
    public Map<String, Object> status(@AuthenticationPrincipal AuthUser user) {
        return Map.of("publicKey", vapid.publicKey(), "subscribed", pushService.isSubscribed(user.id()));
    }

    @PostMapping("/api/me/push/subscriptions")
    public ResponseEntity<Void> subscribe(@RequestBody SubscribeRequest request,
                                          @AuthenticationPrincipal AuthUser user) {
        SubscribeRequest.Keys keys = request.keys() == null ? new SubscribeRequest.Keys(null, null) : request.keys();
        pushService.subscribe(user.id(),
                new PushService.SubscriptionInput(request.endpoint(), keys.p256dh(), keys.auth()));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/me/push/subscriptions")
    public ResponseEntity<Void> unsubscribe(@RequestBody UnsubscribeRequest request,
                                            @AuthenticationPrincipal AuthUser user) {
        pushService.unsubscribe(user.id(), request.endpoint());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/me/push/test")
    public Map<String, Object> test(@AuthenticationPrincipal AuthUser user) {
        List<PushSender.Result> results = pushService.notify(List.of(user.id()), TEST_MESSAGE).join();
        return Map.of("sent", results.stream().filter(r -> r == PushSender.Result.SENT).count(),
                "total", results.size());
    }
}

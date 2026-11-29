package com.pulsein.push;

import com.pulsein.common.ApiException;
import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PushService {

    private static final int AUTH_BYTES = 16;

    private final PushSubscriptionRepository subscriptions;
    private final PushSender sender;
    private final List<String> allowedHosts;

    public PushService(PushSubscriptionRepository subscriptions, PushSender sender,
                       @Value("${app.push.allowed-hosts}") List<String> allowedHosts) {
        this.subscriptions = subscriptions;
        this.sender = sender;
        this.allowedHosts = allowedHosts;
    }

    public record SubscriptionInput(String endpoint, String p256dh, String auth) {
    }

    @Transactional
    public void subscribe(Long userId, SubscriptionInput input) {
        String endpoint = validEndpoint(input.endpoint());
        String p256dh = validKey(input.p256dh(), EcKeys.POINT_BYTES);
        String auth = validKey(input.auth(), AUTH_BYTES);
        subscriptions.findByEndpoint(endpoint).ifPresentOrElse(
                s -> s.renew(userId, p256dh, auth),
                () -> subscriptions.save(new PushSubscription(userId, endpoint, p256dh, auth)));
    }

    public void unsubscribe(Long userId, String endpoint) {
        if (endpoint != null) {
            subscriptions.deleteByEndpointAndUserId(endpoint, userId);
        }
    }

    public boolean isSubscribed(Long userId) {
        return subscriptions.existsByUserId(userId);
    }

    public CompletableFuture<List<PushSender.Result>> notify(Collection<Long> userIds, PushMessage message) {
        if (userIds.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }
        List<PushSubscription> targets = subscriptions.findByUserIdIn(userIds);
        if (targets.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }
        return sender.sendAll(targets, message);
    }

    private String validEndpoint(String endpoint) {
        URI uri;
        try {
            uri = URI.create(String.valueOf(endpoint).trim());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("알림 구독 주소가 올바르지 않아요");
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
        boolean allowed = allowedHosts.stream().anyMatch(h -> host.equals(h) || host.endsWith("." + h));
        if (!"https".equals(uri.getScheme()) || !allowed || endpoint.length() > 1000) {
            throw ApiException.badRequest("지원하지 않는 알림 서비스예요");
        }
        return uri.toString();
    }

    private static String validKey(String value, int bytes) {
        try {
            if (value != null && EcKeys.unb64(value).length == bytes) {
                return value.trim();
            }
        } catch (IllegalArgumentException ignored) {
        }
        throw ApiException.badRequest("알림 구독 키가 올바르지 않아요");
    }
}

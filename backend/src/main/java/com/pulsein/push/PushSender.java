package com.pulsein.push;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class PushSender {

    private static final Logger log = LoggerFactory.getLogger(PushSender.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final String TTL_SECONDS = "600";

    public enum Result {
        SENT,
        GONE,
        FAILED
    }

    private final VapidKeys vapid;
    private final ObjectMapper objectMapper;
    private final PushSubscriptionRepository subscriptions;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public PushSender(VapidKeys vapid, ObjectMapper objectMapper, PushSubscriptionRepository subscriptions) {
        this.vapid = vapid;
        this.objectMapper = objectMapper;
        this.subscriptions = subscriptions;
    }

    public CompletableFuture<List<Result>> sendAll(List<PushSubscription> targets, PushMessage message) {
        byte[] payload = toJson(message);
        List<CompletableFuture<Result>> futures = targets.stream().map(s -> send(s, payload)).toList();
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(v -> futures.stream().map(CompletableFuture::join).toList());
    }

    private CompletableFuture<Result> send(PushSubscription target, byte[] payload) {
        HttpRequest request;
        try {
            byte[] body = WebPushCrypto.encrypt(payload, EcKeys.unb64(target.getP256dh()),
                    EcKeys.unb64(target.getAuth()));
            request = HttpRequest.newBuilder(URI.create(target.getEndpoint()))
                    .timeout(TIMEOUT)
                    .header("TTL", TTL_SECONDS)
                    .header("Urgency", "high")
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("Authorization", vapid.authorization(target.getEndpoint()))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            log.warn("푸시 구독 {} 암호화 실패: {}", target.getId(), e.getMessage());
            subscriptions.deleteByEndpoint(target.getEndpoint());
            return CompletableFuture.completedFuture(Result.GONE);
        }
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(res -> handle(target, res))
                .exceptionally(e -> {
                    log.warn("푸시 전송 실패 (구독 {}): {}", target.getId(), e.getMessage());
                    return Result.FAILED;
                });
    }

    private Result handle(PushSubscription target, HttpResponse<String> res) {
        int status = res.statusCode();
        if (status >= 200 && status < 300) {
            return Result.SENT;
        }
        if (status == 404 || status == 410) {
            subscriptions.deleteByEndpoint(target.getEndpoint());
            return Result.GONE;
        }
        log.warn("푸시 서비스가 {}로 거절했어요 (구독 {}): {}", status, target.getId(), res.body());
        return Result.FAILED;
    }

    private byte[] toJson(PushMessage message) {
        try {
            return objectMapper.writeValueAsBytes(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}

package com.pulsein.push;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.pulsein.common.ApiException;
import com.pulsein.push.PushService.SubscriptionInput;
import java.security.interfaces.ECPublicKey;
import java.util.List;
import org.junit.jupiter.api.Test;

class PushServiceTest {

    private static final String P256DH = EcKeys.b64(EcKeys.encodePoint((ECPublicKey) EcKeys.generate().getPublic()));
    private static final String AUTH = EcKeys.b64(new byte[16]);

    private final PushService service = new PushService(mock(PushSubscriptionRepository.class),
            mock(PushSender.class), List.of("fcm.googleapis.com", "push.apple.com"));

    @Test
    void 알려진_푸시_서비스_주소만_받는다() {
        assertThatCode(() -> subscribe("https://fcm.googleapis.com/fcm/send/abc")).doesNotThrowAnyException();
        assertThatCode(() -> subscribe("https://web.push.apple.com/QGx")).doesNotThrowAnyException();
    }

    @Test
    void 서버가_임의_주소로_요청하게_만들_수_없다() {
        assertThatThrownBy(() -> subscribe("http://fcm.googleapis.com/fcm/send/abc")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> subscribe("https://evil.example.com/x")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> subscribe("https://fcm.googleapis.com.evil.com/x")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> subscribe("https://localhost:8081/api")).isInstanceOf(ApiException.class);
    }

    @Test
    void 키_길이가_틀리면_거절한다() {
        assertThatThrownBy(() -> service.subscribe(1L,
                new SubscriptionInput("https://fcm.googleapis.com/fcm/send/abc", AUTH, AUTH)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.subscribe(1L,
                new SubscriptionInput("https://fcm.googleapis.com/fcm/send/abc", P256DH, "!!")))
                .isInstanceOf(ApiException.class);
    }

    private void subscribe(String endpoint) {
        service.subscribe(1L, new SubscriptionInput(endpoint, P256DH, AUTH));
    }
}

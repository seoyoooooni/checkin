package com.pulsein.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class VapidKeysTest {

    @Test
    void 푸시_서비스가_요구하는_형식으로_서명한다() throws Exception {
        KeyPair pair = EcKeys.generate();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), any(Class.class), any())).thenReturn(
                EcKeys.b64(EcKeys.encodePoint((ECPublicKey) pair.getPublic())),
                EcKeys.b64(EcKeys.encodeScalar((ECPrivateKey) pair.getPrivate())));
        VapidKeys vapid = new VapidKeys(jdbc, "mailto:test@example.com");

        String header = vapid.authorization("https://fcm.googleapis.com/fcm/send/abc");
        String jwt = header.substring("vapid t=".length(), header.indexOf(','));
        JsonNode claims = new ObjectMapper().readTree(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]));

        assertThat(claims.get("aud").isTextual()).isTrue();
        assertThat(claims.get("aud").asText()).isEqualTo("https://fcm.googleapis.com");
        assertThat(claims.get("sub").asText()).isEqualTo("mailto:test@example.com");
        assertThat(header).endsWith(", k=" + vapid.publicKey());
    }
}

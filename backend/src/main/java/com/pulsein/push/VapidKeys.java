package com.pulsein.push;

import io.jsonwebtoken.Jwts;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class VapidKeys {

    private static final String PUBLIC_NAME = "vapid-public";
    private static final String PRIVATE_NAME = "vapid-private";
    private static final Duration TOKEN_TTL = Duration.ofHours(12);

    private final String subject;
    private final ECPublicKey publicKey;
    private final ECPrivateKey privateKey;
    private final String publicKeyText;

    public VapidKeys(JdbcTemplate jdbc, @Value("${app.push.subject}") String subject) {
        this.subject = subject;
        KeyPair pair = loadOrCreate(jdbc);
        this.publicKey = (ECPublicKey) pair.getPublic();
        this.privateKey = (ECPrivateKey) pair.getPrivate();
        this.publicKeyText = EcKeys.b64(EcKeys.encodePoint(publicKey));
    }

    public String publicKey() {
        return publicKeyText;
    }

    String authorization(String endpoint) {
        URI uri = URI.create(endpoint);
        String jwt = Jwts.builder()
                .header().add("typ", "JWT").and()
                .audience().single(uri.getScheme() + "://" + uri.getAuthority())
                .expiration(Date.from(Instant.now().plus(TOKEN_TTL)))
                .subject(subject)
                .signWith(privateKey, Jwts.SIG.ES256)
                .compact();
        return "vapid t=" + jwt + ", k=" + publicKeyText;
    }

    private static KeyPair loadOrCreate(JdbcTemplate jdbc) {
        KeyPair generated = EcKeys.generate();
        String insert = "INSERT INTO app_keys (name, value) VALUES (?, ?) ON CONFLICT (name) DO NOTHING";
        jdbc.update(insert, PUBLIC_NAME, EcKeys.b64(EcKeys.encodePoint((ECPublicKey) generated.getPublic())));
        jdbc.update(insert, PRIVATE_NAME, EcKeys.b64(EcKeys.encodeScalar((ECPrivateKey) generated.getPrivate())));
        String pub = jdbc.queryForObject("SELECT value FROM app_keys WHERE name = ?", String.class, PUBLIC_NAME);
        String priv = jdbc.queryForObject("SELECT value FROM app_keys WHERE name = ?", String.class, PRIVATE_NAME);
        try {
            return new KeyPair(EcKeys.decodePoint(EcKeys.unb64(pub)), EcKeys.decodeScalar(EcKeys.unb64(priv)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("저장된 VAPID 키를 읽지 못했어요", e);
        }
    }
}

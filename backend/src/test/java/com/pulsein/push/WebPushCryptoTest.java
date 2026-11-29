package com.pulsein.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import org.junit.jupiter.api.Test;

class WebPushCryptoTest {

    @Test
    void RFC_8291_예시와_같은_암호문을_만든다() throws Exception {
        KeyPair server = new KeyPair(
                EcKeys.decodePoint(EcKeys.unb64(
                        "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8")),
                EcKeys.decodeScalar(EcKeys.unb64("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw")));
        byte[] uaPublic = EcKeys.unb64(
                "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4");
        byte[] auth = EcKeys.unb64("BTBZMqHH6r4Tts7J_aSIgg");
        byte[] salt = EcKeys.unb64("DGv6ra1nlYgDCS1FRnbzlw");

        byte[] body = WebPushCrypto.encrypt("When I grow up, I want to be a watermelon".getBytes(StandardCharsets.US_ASCII),
                uaPublic, auth, server, salt);

        assertThat(EcKeys.b64(body)).isEqualTo(
                "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27ml"
                        + "mlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPT"
                        + "pK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN");
    }

    @Test
    void 키를_인코딩했다가_되돌려도_같다() throws Exception {
        KeyPair pair = EcKeys.generate();
        byte[] point = EcKeys.encodePoint((ECPublicKey) pair.getPublic());
        byte[] scalar = EcKeys.encodeScalar((ECPrivateKey) pair.getPrivate());

        assertThat(point).hasSize(65);
        assertThat(EcKeys.decodePoint(point)).isEqualTo(pair.getPublic());
        assertThat(EcKeys.decodeScalar(scalar).getS())
                .isEqualTo(((ECPrivateKey) pair.getPrivate()).getS());
    }
}

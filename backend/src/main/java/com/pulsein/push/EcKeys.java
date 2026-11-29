package com.pulsein.push;

import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

final class EcKeys {

    static final int POINT_BYTES = 65;
    private static final int COORD_BYTES = 32;
    private static final ECParameterSpec P256 = p256();

    private EcKeys() {
    }

    static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] encodePoint(ECPublicKey key) {
        byte[] out = new byte[POINT_BYTES];
        out[0] = 0x04;
        writeCoord(key.getW().getAffineX(), out, 1);
        writeCoord(key.getW().getAffineY(), out, 1 + COORD_BYTES);
        return out;
    }

    static ECPublicKey decodePoint(byte[] point) throws GeneralSecurityException {
        if (point.length != POINT_BYTES || point[0] != 0x04) {
            throw new GeneralSecurityException("P-256 공개키 형식이 아니에요");
        }
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(point, 1, 1 + COORD_BYTES));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(point, 1 + COORD_BYTES, POINT_BYTES));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), P256));
    }

    static byte[] encodeScalar(ECPrivateKey key) {
        byte[] out = new byte[COORD_BYTES];
        writeCoord(key.getS(), out, 0);
        return out;
    }

    static ECPrivateKey decodeScalar(byte[] scalar) throws GeneralSecurityException {
        return (ECPrivateKey) KeyFactory.getInstance("EC")
                .generatePrivate(new ECPrivateKeySpec(new BigInteger(1, scalar), P256));
    }

    static String b64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static byte[] unb64(String text) {
        return Base64.getUrlDecoder().decode(text.trim().replace('+', '-').replace('/', '_').replace("=", ""));
    }

    private static void writeCoord(BigInteger value, byte[] out, int offset) {
        byte[] raw = value.toByteArray();
        int start = Math.max(0, raw.length - COORD_BYTES);
        int len = raw.length - start;
        System.arraycopy(raw, start, out, offset + COORD_BYTES - len, len);
    }

    private static ECParameterSpec p256() {
        try {
            AlgorithmParameters params = AlgorithmParameters.getInstance("EC");
            params.init(new ECGenParameterSpec("secp256r1"));
            return params.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}

package com.pulsein.token;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TokenServiceTest {

    private final TokenService tokens = new TokenService(5);

    @Test
    void codeIsSixDigitsAndDeterministic() {
        byte[] secret = tokens.newSecret();
        String a = tokens.code(secret, 1234L);
        assertThat(a).hasSize(TokenService.CODE_LENGTH).containsOnlyDigits();
        assertThat(tokens.code(secret, 1234L)).isEqualTo(a);
    }

    @Test
    void differentSecretsGiveDifferentCodes() {
        byte[] s1 = tokens.newSecret();
        byte[] s2 = tokens.newSecret();
        int same = 0;
        for (long slot = 0; slot < 200; slot++) {
            if (tokens.code(s1, slot).equals(tokens.code(s2, slot))) {
                same++;
            }
        }
        assertThat(same).isLessThan(3);
    }

    @Test
    void acceptsCurrentAndPreviousSlotOnly() {
        byte[] secret = tokens.newSecret();
        long now = 1_800_000_000_000L;
        long slot = tokens.slotOf(5, now);
        assertThat(tokens.matchesRecent(secret, 5, tokens.code(secret, slot), now)).isTrue();
        assertThat(tokens.matchesRecent(secret, 5, tokens.code(secret, slot - 1), now)).isTrue();
        String old = tokens.code(secret, slot - 2);
        boolean collides = old.equals(tokens.code(secret, slot)) || old.equals(tokens.code(secret, slot - 1));
        assertThat(tokens.matchesRecent(secret, 5, old, now)).isEqualTo(collides);
    }

    @Test
    void tickExpiresAtSlotBoundary() {
        byte[] secret = tokens.newSecret();
        long now = 1_800_000_002_345L;
        TokenService.TokenTick tick = tokens.tick(secret, 5, now);
        assertThat(tick.expiresAt()).isEqualTo((now / 5000 + 1) * 5000);
        assertThat(tick.token()).isEqualTo(tokens.code(secret, now / 5000));
    }

    @Test
    void wellFormedMeansSixDigits() {
        assertThat(TokenService.isWellFormed("012345")).isTrue();
        assertThat(TokenService.isWellFormed("12345")).isFalse();
        assertThat(TokenService.isWellFormed("12345a")).isFalse();
        assertThat(TokenService.isWellFormed(null)).isFalse();
    }
}

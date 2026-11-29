package com.pulsein.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CidrMatcherTest {

    @Test
    void matchesIpv4Blocks() {
        CidrMatcher m = CidrMatcher.parse("165.246.0.0/16, 10.0.0.0/8");
        assertThat(m.matches("165.246.12.34")).isTrue();
        assertThat(m.matches("10.255.0.1")).isTrue();
        assertThat(m.matches("165.247.0.1")).isFalse();
        assertThat(m.matches("8.8.8.8")).isFalse();
    }

    @Test
    void handlesPartialPrefixAndSingleHost() {
        CidrMatcher m = CidrMatcher.parse("192.168.1.128/25,1.2.3.4");
        assertThat(m.matches("192.168.1.200")).isTrue();
        assertThat(m.matches("192.168.1.100")).isFalse();
        assertThat(m.matches("1.2.3.4")).isTrue();
        assertThat(m.matches("1.2.3.5")).isFalse();
    }

    @Test
    void matchesIpv6AndMappedIpv4() {
        CidrMatcher m = CidrMatcher.parse("2001:db8::/32,10.0.0.0/8");
        assertThat(m.matches("2001:db8:1::5")).isTrue();
        assertThat(m.matches("2001:db9::1")).isFalse();
        assertThat(m.matches("::ffff:10.1.2.3")).isTrue();
    }

    @Test
    void emptySpecMatchesNothing() {
        CidrMatcher m = CidrMatcher.parse(" ");
        assertThat(m.isEmpty()).isTrue();
        assertThat(m.matches("1.2.3.4")).isFalse();
    }

    @Test
    void rejectsHostnamesAndBadPrefix() {
        assertThat(CidrMatcher.parse("10.0.0.0/8").matches("example.com")).isFalse();
        assertThatThrownBy(() -> CidrMatcher.parse("10.0.0.0/33")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CidrMatcher.parse("example.com/8")).isInstanceOf(IllegalArgumentException.class);
    }
}

package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ClientIps}.
 *
 * @author Claude Code
 */
class ClientIpsTest {

    @ParameterizedTest
    @NullAndEmptySource
    void missingAddress_isUnknown(String address) {
        assertThat(ClientIps.keyOf(address)).isEqualTo("unknown");
    }

    @Test
    void ipv4_isUsedAsIs_alsoWhenMapped() {
        assertThat(ClientIps.keyOf("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ClientIps.keyOf("::ffff:203.0.113.7")).isEqualTo("203.0.113.7");
    }

    @Test
    void ipv6_isKeyedByItsFirst64Bits() {
        assertThat(ClientIps.keyOf("2001:db8:1:2:aaaa::1"))
                .isEqualTo(ClientIps.keyOf("2001:db8:1:2:ffff:ffff:ffff:ffff"))
                .isEqualTo("20010db800010002/64");
        assertThat(ClientIps.keyOf("2001:db8:1:3::1")).isNotEqualTo(ClientIps.keyOf("2001:db8:1:2::1"));
        assertThat(ClientIps.keyOf("fe80::1%eth0")).isEqualTo("fe80000000000000/64");
    }
}

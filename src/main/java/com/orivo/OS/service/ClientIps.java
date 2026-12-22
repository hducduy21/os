package com.orivo.OS.service;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;

/**
 * Turns a client address into a rate limit key (SD-epic-10 §8). An IPv6 client usually owns a whole /64 network, so
 * IPv6 addresses are keyed by their first 64 bits; IPv4 (also IPv4-mapped) addresses are used as they are.
 *
 * @author Claude Code
 */
public final class ClientIps {

    private static final int PREFIX_BYTES = 8;

    private ClientIps() {
    }

    /**
     * Returns the rate limit key of a client.
     *
     * @param remoteAddr the value of {@code request.getRemoteAddr()}; may be null
     * @return the key, never null
     */
    public static String keyOf(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return "unknown";
        }
        if (remoteAddr.indexOf(':') < 0) {
            return remoteAddr;
        }
        int zone = remoteAddr.indexOf('%');
        try {
            // a value with a colon is only ever parsed as a literal, never resolved through DNS
            InetAddress address = InetAddress.getByName(zone < 0 ? remoteAddr : remoteAddr.substring(0, zone));
            return address instanceof Inet6Address
                    ? HexFormat.of().formatHex(address.getAddress(), 0, PREFIX_BYTES) + "/64"
                    : address.getHostAddress();
        } catch (UnknownHostException e) {
            return remoteAddr;
        }
    }
}

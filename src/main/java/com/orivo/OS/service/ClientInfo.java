package com.orivo.OS.service;

/**
 * Where a signature request came from (US-119, SD-epic-3 §24.5). Personal data: {@code toString} shows nothing.
 *
 * @param ip        the client address, never blank, at most {@value #IP_MAX} characters
 * @param userAgent the cleaned {@code User-Agent}, at most {@value #USER_AGENT_MAX} characters; null when not sent
 * @author Claude Code
 */
public record ClientInfo(String ip, String userAgent) {

    /** Longest textual IP address. */
    public static final int IP_MAX = 45;
    /** Stored length of the user agent. */
    public static final int USER_AGENT_MAX = 512;

    private static final String UNKNOWN_IP = "unknown";

    /**
     * Cleans the request values.
     *
     * @param remoteAddr      {@code request.getRemoteAddr()}; never a header value (the server already applies the
     *                        trusted proxy's {@code X-Forwarded-For})
     * @param userAgentHeader the raw {@code User-Agent} header; may be null
     * @return the client info
     */
    public static ClientInfo of(String remoteAddr, String userAgentHeader) {
        return new ClientInfo(cleanIp(remoteAddr), cleanUserAgent(userAgentHeader));
    }

    private static String cleanIp(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return UNKNOWN_IP;
        }
        int zone = remoteAddr.indexOf('%');
        String ip = (zone < 0 ? remoteAddr : remoteAddr.substring(0, zone)).strip();
        return ip.isEmpty() ? UNKNOWN_IP : cut(ip, IP_MAX);
    }

    private static String cleanUserAgent(String header) {
        if (header == null) {
            return null;
        }
        String cleaned = header.codePoints().filter(cp -> !Character.isISOControl(cp))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString().strip();
        return cleaned.isEmpty() ? null : cut(cleaned, USER_AGENT_MAX);
    }

    private static String cut(String value, int max) {
        return value.codePointCount(0, value.length()) <= max ? value
                : value.substring(0, value.offsetByCodePoints(0, max));
    }

    /**
     * Hides the values.
     *
     * @return a log-safe text
     */
    @Override
    public String toString() {
        return "ClientInfo[hidden]";
    }
}

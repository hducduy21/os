package com.orivo.OS.config;

import java.util.Optional;

/**
 * Kind of JWT issued by {@link JwtService}, stored in the {@code type} claim.
 * Only {@link #ACCESS} tokens authenticate API requests and STOMP connections;
 * only {@link #REFRESH} tokens are accepted by {@code /api/auth/refresh}.
 *
 * @author Claude Code
 */
public enum TokenType {

    /** Short-lived token sent as {@code Authorization: Bearer}. */
    ACCESS("access"),

    /** Long-lived token exchanged for a new pair at {@code /api/auth/refresh}. */
    REFRESH("refresh");

    /** Name of the JWT claim holding the token type. */
    public static final String CLAIM = "type";

    private final String claimValue;

    TokenType(String claimValue) {
        this.claimValue = claimValue;
    }

    /**
     * Returns the value written to the {@code type} claim.
     *
     * @return the claim value, e.g. {@code "access"}
     * @author Claude Code
     */
    public String claimValue() {
        return claimValue;
    }

    /**
     * Resolves a token type from a raw {@code type} claim value (exact, case-sensitive match).
     *
     * @param claimValue the raw claim value, may be null (legacy tokens without {@code type})
     * @return the matching type, or empty when absent or unknown
     * @author Claude Code
     */
    public static Optional<TokenType> fromClaim(String claimValue) {
        if (claimValue == null) {
            return Optional.empty();
        }
        for (TokenType type : values()) {
            if (type.claimValue.equals(claimValue)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}

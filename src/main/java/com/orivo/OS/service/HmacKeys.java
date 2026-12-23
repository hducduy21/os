package com.orivo.OS.service;

import com.orivo.OS.config.JwtService;
import com.orivo.OS.config.RawPropertyLookup;
import org.springframework.core.env.ConfigurableEnvironment;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

/**
 * HMAC-SHA256 and the key rule shared by {@link LeadLinkTokens} and {@link SignCodes}: an optional own secret, else a key
 * derived from {@code JWT_SECRET} with a label of its own. Secrets are read literally (BUG-051 rule) and never logged.
 *
 * @author Claude Code
 */
final class HmacKeys {

    /** Minimum length of a configured secret. */
    static final int MIN_SECRET_LENGTH = 32;

    private static final String HMAC = "HmacSHA256";

    private HmacKeys() {
    }

    /**
     * Resolves a key.
     *
     * @param environment the application environment
     * @param property    the property of the optional secret
     * @param envName     its environment variable, for the error message
     * @param label       the derivation label used when the secret is blank; unique per purpose
     * @return the key
     * @throws IllegalStateException when the configured secret is too short, or it is blank and the JWT secret is
     *                               missing (the message names the property only)
     */
    static SecretKeySpec resolve(ConfigurableEnvironment environment, String property, String envName, byte[] label) {
        String secret = RawPropertyLookup.resolveLiteral(environment, property).orElse("");
        if (!secret.isBlank()) {
            if (secret.length() < MIN_SECRET_LENGTH) {
                throw new IllegalStateException(property + " (" + envName + ") must be at least "
                        + MIN_SECRET_LENGTH + " characters");
            }
            return keyOf(secret.getBytes(StandardCharsets.UTF_8));
        }
        String jwtSecret = RawPropertyLookup.resolveLiteral(environment, JwtService.SECRET_PROPERTY).orElse("");
        if (jwtSecret.isBlank()) {
            throw new IllegalStateException(JwtService.SECRET_TOO_SHORT_MESSAGE);
        }
        return keyOf(hmac(keyOf(jwtSecret.getBytes(StandardCharsets.UTF_8)), label));
    }

    /**
     * Computes HMAC-SHA256 over the concatenated parts.
     *
     * @param key   the key
     * @param parts the message parts
     * @return the 32-byte MAC
     */
    static byte[] hmac(SecretKeySpec key, byte[]... parts) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(key);
            for (byte[] part : parts) {
                mac.update(part);
            }
            return mac.doFinal();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
    }

    private static SecretKeySpec keyOf(byte[] bytes) {
        return new SecretKeySpec(bytes, HMAC);
    }
}

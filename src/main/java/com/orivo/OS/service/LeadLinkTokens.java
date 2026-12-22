package com.orivo.OS.service;

import com.orivo.OS.config.JwtService;
import com.orivo.OS.config.RawPropertyLookup;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The only place that builds and verifies share tokens of project leads (US-103, SD-epic-10 §3):
 * {@code base64url(linkId || HMAC-SHA256(key, context || linkId))}, 64 characters. Only the random {@code linkId} is
 * stored, so the token can be recomputed at any time and a database leak alone gives no working link.
 * <p>
 * Key: {@value #SECRET_PROPERTY} ({@code APP_LEADS_LINK_SECRET}, at least {@value #MIN_SECRET_LENGTH} characters) or,
 * when blank, a key derived from {@code JWT_SECRET}. Both are read literally (BUG-051 rule). Neither a secret, a token
 * nor a share URL may ever be logged.
 *
 * @author Claude Code
 */
@Component
public class LeadLinkTokens {

    /** Property of the optional link secret. */
    public static final String SECRET_PROPERTY = "app.leads.link-secret";
    /** Minimum length of a configured link secret. */
    public static final int MIN_SECRET_LENGTH = 32;
    /** Length of every token. */
    public static final int TOKEN_LENGTH = 64;

    private static final String HMAC = "HmacSHA256";
    private static final byte[] TOKEN_CONTEXT = "orivo:project-lead-link:v1:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] KEY_CONTEXT = "orivo:project-lead-link-key:v1".getBytes(StandardCharsets.UTF_8);
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{" + TOKEN_LENGTH + "}");
    private static final int ID_BYTES = 16;

    private final SecretKeySpec key;

    /**
     * Resolves the signing key.
     *
     * @param environment the application environment
     * @throws IllegalStateException when the configured link secret is too short, or it is blank and the JWT secret is
     *                               missing (the message names the property only)
     */
    public LeadLinkTokens(ConfigurableEnvironment environment) {
        this.key = resolveKey(environment);
    }

    /**
     * Builds the token of a link id; the same id always gives the same token.
     *
     * @param linkId the stored random link id
     * @return the 64-character token
     */
    public String issue(UUID linkId) {
        byte[] id = toBytes(linkId);
        byte[] token = ByteBuffer.allocate(ID_BYTES + 32).put(id).put(hmac(key, TOKEN_CONTEXT, id)).array();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
    }

    /**
     * Verifies a token (length and alphabet, then constant-time MAC comparison).
     *
     * @param token the value sent by the client; may be null
     * @return the link id, or empty for any value this server did not issue
     */
    public Optional<UUID> verify(String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            return Optional.empty();
        }
        byte[] decoded = Base64.getUrlDecoder().decode(token);
        byte[] id = Arrays.copyOfRange(decoded, 0, ID_BYTES);
        byte[] mac = Arrays.copyOfRange(decoded, ID_BYTES, decoded.length);
        if (!MessageDigest.isEqual(hmac(key, TOKEN_CONTEXT, id), mac)) {
            return Optional.empty();
        }
        ByteBuffer buffer = ByteBuffer.wrap(id);
        return Optional.of(new UUID(buffer.getLong(), buffer.getLong()));
    }

    private static SecretKeySpec resolveKey(ConfigurableEnvironment environment) {
        String secret = RawPropertyLookup.resolveLiteral(environment, SECRET_PROPERTY).orElse("");
        if (!secret.isBlank()) {
            if (secret.length() < MIN_SECRET_LENGTH) {
                throw new IllegalStateException(SECRET_PROPERTY + " (APP_LEADS_LINK_SECRET) must be at least "
                        + MIN_SECRET_LENGTH + " characters");
            }
            return keyOf(secret.getBytes(StandardCharsets.UTF_8));
        }
        String jwtSecret = RawPropertyLookup.resolveLiteral(environment, JwtService.SECRET_PROPERTY).orElse("");
        if (jwtSecret.isBlank()) {
            throw new IllegalStateException(JwtService.SECRET_TOO_SHORT_MESSAGE);
        }
        return keyOf(hmac(keyOf(jwtSecret.getBytes(StandardCharsets.UTF_8)), KEY_CONTEXT));
    }

    private static SecretKeySpec keyOf(byte[] bytes) {
        return new SecretKeySpec(bytes, HMAC);
    }

    private static byte[] hmac(SecretKeySpec key, byte[]... parts) {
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

    private static byte[] toBytes(UUID id) {
        return ByteBuffer.allocate(ID_BYTES).putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits()).array();
    }
}

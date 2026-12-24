package com.orivo.OS.service;

import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.stereotype.Component;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The only place that creates and hashes signing codes (US-119, SD-epic-3 §24.4). The stored value is
 * {@code HMAC-SHA256(key, label || otpId || '|' || code)}: with a plain hash all one million codes could be tried from a
 * leaked table. Key: {@value #SECRET_PROPERTY} ({@code APP_SIGN_CODE_SECRET}) or, when blank, derived from
 * {@code JWT_SECRET}; changing it only voids codes in flight. A code may never be logged or put in an exception.
 *
 * @author Claude Code
 */
@Component
public class SignCodes {

    /** Property of the optional secret. */
    public static final String SECRET_PROPERTY = "app.sign-code.secret";

    private static final int CODE_BOUND = 1_000_000;
    private static final Pattern CODE = Pattern.compile("[0-9]{6}");
    private static final byte[] HASH_CONTEXT = "orivo:sign-code:v1:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] KEY_CONTEXT = "orivo:sign-code-key:v1".getBytes(StandardCharsets.UTF_8);

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    /**
     * Resolves the key.
     *
     * @param environment the application environment
     * @throws IllegalStateException when the configured secret is shorter than 32 characters
     */
    public SignCodes(ConfigurableEnvironment environment) {
        this.key = HmacKeys.resolve(environment, SECRET_PROPERTY, "APP_SIGN_CODE_SECRET", KEY_CONTEXT);
    }

    /**
     * Creates a random code.
     *
     * @return 6 digits, leading zeros kept
     */
    public String generate() {
        return String.format(Locale.ROOT, "%06d", random.nextInt(CODE_BOUND));
    }

    /**
     * Whether a value has the form of a code.
     *
     * @param value the value; may be null
     * @return true for exactly 6 ASCII digits
     */
    public static boolean isWellFormed(String value) {
        return value != null && CODE.matcher(value).matches();
    }

    /**
     * Hashes a code for storage.
     *
     * @param otpId the id of its row
     * @param code  the code
     * @return lower-case hex, 64 characters
     */
    public String hash(UUID otpId, String code) {
        return HexFormat.of().formatHex(HmacKeys.hmac(key, HASH_CONTEXT,
                (otpId + "|" + code).getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Compares a code with a stored hash in constant time.
     *
     * @param otpId the id of the row
     * @param code  the entered code
     * @param hash  the stored hash
     * @return whether they match
     */
    public boolean matches(UUID otpId, String code, String hash) {
        return MessageDigest.isEqual(hash(otpId, code).getBytes(StandardCharsets.US_ASCII),
                hash.getBytes(StandardCharsets.US_ASCII));
    }
}

package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link SignCodes} and the key rule of {@code HmacKeys} (US-119).
 *
 * @author Claude Code
 */
class SignCodesTest {

    private static final String SECRET = "a-sign-code-secret-of-32-characters!!";
    private static final String JWT = "jwt-secret-used-to-derive-the-key-0123456789-0123456789-abcdef";

    private final SignCodes codes = of(SECRET, JWT);
    private final UUID id = UUID.randomUUID();

    @Test
    void generate_alwaysSixDigits() {
        for (int i = 0; i < 500; i++) {
            assertThat(SignCodes.isWellFormed(codes.generate())).isTrue();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12345", "1234567", "12345a", " 123456", "١٢٣٤٥٦"})
    void isWellFormed_rejectsOtherValues(String value) {
        assertThat(SignCodes.isWellFormed(value)).isFalse();
    }

    @Test
    void hash_isBoundToTheRowAndTheKey() {
        String hash = codes.hash(id, "012345");

        assertThat(hash).matches("[0-9a-f]{64}");
        assertThat(codes.matches(id, "012345", hash)).isTrue();
        assertThat(codes.matches(id, "012346", hash)).isFalse();
        assertThat(codes.matches(UUID.randomUUID(), "012345", hash)).isFalse();
        assertThat(of(SECRET + "x", JWT).matches(id, "012345", hash)).isFalse();
    }

    @Test
    void blankSecret_derivesTheKeyFromTheJwtSecret() {
        String hash = of("", JWT).hash(id, "012345");

        assertThat(of("  ", JWT).matches(id, "012345", hash)).isTrue();
        assertThat(of("", JWT + "x").matches(id, "012345", hash)).isFalse();
    }

    @Test
    void shortSecretOrNoSecretAtAll_failsStartupWithoutPrintingIt() {
        assertThatThrownBy(() -> of("too-short-secret", JWT)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_SIGN_CODE_SECRET").hasMessageNotContaining("too-short-secret");
        assertThatThrownBy(() -> new SignCodes(new MockEnvironment())).isInstanceOf(IllegalStateException.class);
    }

    /** Invitation links already sent must survive the move of the key rule into {@code HmacKeys}. */
    @Test
    void leadLinkToken_derivedKeyUnchangedByTheRefactor() throws GeneralSecurityException {
        UUID linkId = UUID.fromString("00000000-0000-0001-0000-000000000002");
        byte[] bytes = ByteBuffer.allocate(16).putLong(linkId.getMostSignificantBits())
                .putLong(linkId.getLeastSignificantBits()).array();
        byte[] key = hmac(JWT.getBytes(StandardCharsets.UTF_8), utf8("orivo:project-lead-link-key:v1"));
        byte[] mac = hmac(key, utf8("orivo:project-lead-link:v1:"), bytes);
        String expected = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(ByteBuffer.allocate(48).put(bytes).put(mac).array());

        assertThat(new LeadLinkTokens(new MockEnvironment().withProperty("app.jwt.secret", JWT)).issue(linkId))
                .isEqualTo(expected);
    }

    private static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] hmac(byte[] key, byte[]... parts) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        for (byte[] part : parts) {
            mac.update(part);
        }
        return mac.doFinal();
    }

    private static SignCodes of(String secret, String jwtSecret) {
        return new SignCodes(new MockEnvironment()
                .withProperty(SignCodes.SECRET_PROPERTY, secret)
                .withProperty("app.jwt.secret", jwtSecret));
    }
}

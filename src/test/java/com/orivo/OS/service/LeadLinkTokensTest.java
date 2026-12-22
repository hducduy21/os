package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link LeadLinkTokens} (US-103).
 *
 * @author Claude Code
 */
class LeadLinkTokensTest {

    private static final String SECRET = "a-link-secret-of-at-least-32-characters";
    private static final String JWT = "jwt-secret-used-to-derive-the-link-key-0123456789-0123456789-abcdef";

    private final LeadLinkTokens tokens = of(SECRET, JWT);
    private final UUID linkId = UUID.randomUUID();

    @Test
    void issue_isStableUrlSafeAndVerifiesBackToTheId() {
        String token = tokens.issue(linkId);

        assertThat(token).hasSize(LeadLinkTokens.TOKEN_LENGTH).matches("[A-Za-z0-9_-]+");
        assertThat(tokens.issue(linkId)).isEqualTo(token);
        assertThat(of(SECRET, JWT).verify(token)).contains(linkId);
        assertThat(tokens.issue(UUID.randomUUID())).isNotEqualTo(token);
    }

    @Test
    void verify_everyTamperedPosition_isRejected() {
        String token = tokens.issue(linkId);
        // the last character of an unpadded 48 byte value carries 6 full bits, so every position matters
        for (int i = 0; i < token.length(); i++) {
            char changed = token.charAt(i) == 'A' ? 'B' : 'A';
            String tampered = token.substring(0, i) + changed + token.substring(i + 1);
            assertThat(tokens.verify(tampered)).as("position %d", i).isEmpty();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "short", "!!!!", "é"})
    void verify_garbage_isEmpty(String value) {
        assertThat(tokens.verify(value)).isEmpty();
    }

    @Test
    void verify_wrongLengthOrAlphabet_isEmpty() {
        String token = tokens.issue(linkId);

        assertThat(tokens.verify(token.substring(1))).isEmpty();
        assertThat(tokens.verify(token + "A")).isEmpty();
        assertThat(tokens.verify("+" + token.substring(1))).isEmpty();
    }

    @Test
    void differentKeys_doNotAcceptEachOthersTokens() {
        String token = tokens.issue(linkId);

        assertThat(of(SECRET + "x", JWT).verify(token)).isEmpty();
        assertThat(of("", JWT).verify(token)).isEmpty();
    }

    @Test
    void blankLinkSecret_derivesTheKeyFromTheJwtSecret() {
        LeadLinkTokens derived = of("   ", JWT);

        assertThat(derived.verify(of("", JWT).issue(linkId))).contains(linkId);
        assertThat(of("", JWT + "x").verify(derived.issue(linkId))).isEmpty();
    }

    @Test
    void shortLinkSecret_failsNamingOnlyTheProperty() {
        String secret = "only-31-characters-long-secret!";
        assertThat(secret).hasSize(31);

        assertThatThrownBy(() -> of(secret, JWT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(LeadLinkTokens.SECRET_PROPERTY)
                .hasMessageNotContaining(secret);
        assertThat(of(secret + "x", JWT).issue(linkId)).isNotBlank();
    }

    @Test
    void noSecretAtAll_fails() {
        assertThatThrownBy(() -> new LeadLinkTokens(new MockEnvironment())).isInstanceOf(IllegalStateException.class);
    }

    private static LeadLinkTokens of(String linkSecret, String jwtSecret) {
        return new LeadLinkTokens(new MockEnvironment()
                .withProperty(LeadLinkTokens.SECRET_PROPERTY, linkSecret)
                .withProperty("app.jwt.secret", jwtSecret));
    }
}

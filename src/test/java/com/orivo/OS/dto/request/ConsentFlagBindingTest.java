package com.orivo.OS.dto.request;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Strict JSON binding of {@code privacyPolicyAccepted} on {@link RegisterRequest} and {@link GoogleAuthRequest}
 * (US-13, BUG-081/082): only the JSON boolean {@code true} is consent.
 *
 * @author Claude Code
 */
class ConsentFlagBindingTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void isAccepted_onlyBooleanTrue() {
        assertThat(ConsentFlag.isAccepted(Boolean.TRUE)).isTrue();
        assertThat(ConsentFlag.isAccepted(Boolean.FALSE)).isFalse();
        assertThat(ConsentFlag.isAccepted(null)).isFalse();
        assertThat(ConsentFlag.isAccepted("true")).isFalse();
        assertThat(ConsentFlag.isAccepted(1)).isFalse();
        assertThat(ConsentFlag.isAccepted(Map.of())).isFalse();
        assertThat(ConsentFlag.isAccepted(List.of(true))).isFalse();
    }

    @Test
    void register_jsonTrue_isAccepted() {
        assertThat(register("true").isPrivacyPolicyAccepted()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "null", "\"true\"", "\"TRUE\"", "1", "0", "1.0", "\"\"", "{}", "[true]"})
    void register_nonTrueValues_bindAsNotAccepted(String value) {
        assertThat(register(value).isPrivacyPolicyAccepted()).isFalse();
    }

    @Test
    void register_absent_isNotAccepted() {
        RegisterRequest request = mapper.readValue("{\"email\":\"a@b.co\"}", RegisterRequest.class);

        assertThat(request.isPrivacyPolicyAccepted()).isFalse();
        assertThat(request.getEmail()).isEqualTo("a@b.co");
    }

    @Test
    void register_javaSetter_stillWorks() {
        RegisterRequest request = new RegisterRequest();
        request.setPrivacyPolicyAccepted(true);

        assertThat(request.isPrivacyPolicyAccepted()).isTrue();
    }

    @Test
    void google_jsonTrue_isAccepted() {
        assertThat(google("true").isPrivacyPolicyAccepted()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "null", "\"true\"", "1", "{}"})
    void google_nonTrueValues_bindAsNotAccepted(String value) {
        assertThat(google(value).isPrivacyPolicyAccepted()).isFalse();
    }

    private RegisterRequest register(String value) {
        return mapper.readValue("{\"email\":\"a@b.co\",\"privacyPolicyAccepted\":" + value + "}", RegisterRequest.class);
    }

    private GoogleAuthRequest google(String value) {
        return mapper.readValue("{\"code\":\"c\",\"redirectUri\":\"r\",\"privacyPolicyAccepted\":" + value + "}",
                GoogleAuthRequest.class);
    }
}

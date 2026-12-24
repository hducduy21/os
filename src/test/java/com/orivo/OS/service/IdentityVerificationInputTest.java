package com.orivo.OS.service;

import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Unit tests of {@link IdentityVerificationInput} (US-116).
 *
 * @author Claude Code
 */
class IdentityVerificationInputTest {

    private static IdentityVerificationRequest request(String method, String note, Integer revision) {
        return new IdentityVerificationRequest(method, note, revision);
    }

    private static FieldValidationException errors(IdentityVerificationRequest request) {
        return catchThrowableOfType(FieldValidationException.class, () -> IdentityVerificationInput.from(request));
    }

    @ParameterizedTest
    @EnumSource(IdentityVerificationMethod.class)
    void from_everyMethod_isAccepted(IdentityVerificationMethod method) {
        assertThat(IdentityVerificationInput.from(request(method.name(), "ok", 1)))
                .isEqualTo(new IdentityVerificationInput(method, "ok", 1));
    }

    @Test
    void from_note_isTrimmedAndLineEndingsNormalized() {
        assertThat(IdentityVerificationInput.from(request("OTHER", "  a\r\nb\u0000  ", 0)).note())
                .isEqualTo("a\nb");
    }

    @Test
    void from_noteOfExactly1000CodePoints_isAccepted() {
        String note = "\uD83D\uDE00".repeat(1000);

        assertThat(IdentityVerificationInput.from(request("OTHER", "  " + note + "  ", 1)).note()).isEqualTo(note);
    }

    @Test
    void from_noteOf1001CodePoints_isFieldError() {
        assertThat(errors(request("OTHER", "a".repeat(1001), 1)).getFieldErrors()).containsOnlyKeys("note");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\r\n"})
    void from_blankNote_isFieldError(String note) {
        assertThat(errors(request("OTHER", note, 1)).getFieldErrors()).containsOnlyKeys("note");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "video_call", "EKYC"})
    void from_missingOrUnknownMethod_isFieldError(String method) {
        assertThat(errors(request(method, "ok", 1)).getFieldErrors()).containsOnlyKeys("method");
    }

    @Test
    void from_nullRevision_isFieldError() {
        assertThat(errors(request("OTHER", "ok", null)).getFieldErrors()).containsOnlyKeys("documentRevision");
    }

    @Test
    void from_nullBody_reportsAllFields() {
        FieldValidationException e = errors(null);

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getFieldErrors()).containsOnlyKeys("method", "note", "documentRevision");
    }

    @Test
    void requestToString_neverContainsTheNote() {
        assertThat(request("OTHER", "SECRET-NOTE", 1).toString()).doesNotContain("SECRET-NOTE");
    }
}

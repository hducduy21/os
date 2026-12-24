package com.orivo.OS.service;

import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.request.ValidationRules;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.exception.FieldValidationException;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Validated identity verification input (US-116, SD-epic-3 §24.2). Never log it: the note is personal data.
 *
 * @param method           how the identity was verified
 * @param note             the trimmed note
 * @param documentRevision the document revision the admin verified for
 * @author Claude Code
 */
public record IdentityVerificationInput(IdentityVerificationMethod method, String note, int documentRevision) {

    private static final String METHOD_INVALID = "must be one of VIDEO_CALL, IN_PERSON, PHONE_CALL, OTHER";

    /**
     * Checks the request; nothing is loaded and all field errors are reported at once.
     *
     * @param request the request body; null counts as every field missing
     * @return the validated input
     * @throws FieldValidationException {@code VALIDATION_ERROR} with
     *         {@code fieldErrors.method|note|documentRevision}
     */
    public static IdentityVerificationInput from(IdentityVerificationRequest request) {
        IdentityVerificationRequest in = request != null ? request : new IdentityVerificationRequest();
        Map<String, String> errors = new LinkedHashMap<>();

        IdentityVerificationMethod method = null;
        if (in.getMethod() == null || in.getMethod().isBlank()) {
            errors.put("method", ValidationRules.REQUIRED);
        } else {
            method = Arrays.stream(IdentityVerificationMethod.values())
                    .filter(value -> value.name().equals(in.getMethod()))
                    .findFirst().orElse(null);
            if (method == null) {
                errors.put("method", METHOD_INVALID);
            }
        }

        String note = ReasonText.normalize(in.getNote());
        ReasonText.error(note).ifPresent(error -> errors.put("note", error));

        if (in.getDocumentRevision() == null) {
            errors.put("documentRevision", ValidationRules.REQUIRED);
        }
        if (!errors.isEmpty()) {
            throw new FieldValidationException(errors);
        }
        return new IdentityVerificationInput(method, note, in.getDocumentRevision());
    }
}

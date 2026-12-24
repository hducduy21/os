package com.orivo.OS.service;

import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rejects signer values the document font cannot print, e.g. Chinese or Japanese names (US-135, SD-epic-16 §6): a
 * missing glyph would leave a blank name in the contract. Used for GLOBAL projects. Reasons never echo the values.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SignerInfoPrintCheck {

    /** Reason given for each field that cannot be printed. */
    public static final String REASON = "use Latin characters as in the passport";

    private final PdfOverlayService pdfOverlayService;

    /**
     * Checks the name, ID number and address.
     *
     * @param signer the validated signer information
     * @throws FieldValidationException {@code INVALID_SIGNER_INFO} (400) with every field that cannot be printed
     */
    public void requirePrintable(SignerInfo signer) {
        log.info("requirePrintable - start");
        Map<String, String> errors = new LinkedHashMap<>();
        check(SignerInfoValidator.NAME_FIELD, signer.getName(), errors);
        check(SignerInfoValidator.ID_NUMBER_FIELD, signer.getIdNumber(), errors);
        check(SignerInfoValidator.ADDRESS_FIELD, signer.getAddress(), errors);
        if (!errors.isEmpty()) {
            log.warn("requirePrintable - rejected fields={}", errors.keySet());
            throw new FieldValidationException(ErrorCode.INVALID_SIGNER_INFO, errors);
        }
        log.info("requirePrintable - end");
    }

    private void check(String field, String value, Map<String, String> errors) {
        // line breaks and tabs have no glyph but are laid out by the template
        if (value != null && !pdfOverlayService.canRender(value.replaceAll("\\s", " "))) {
            errors.put(field, REASON);
        }
    }
}

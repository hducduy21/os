package com.orivo.OS.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Body of the owner's contract signature (US-21, {@code POST /api/projects/{id}/contract/customer-sign},
 * SD-epic-3 §5.3, §20.2). Rules are applied by {@link com.orivo.OS.service.CustomerSignValidator}. The image
 * and the code are never part of {@code toString}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = {"signatureImage", "otpCode"})
public class CustomerSignRequest {
    /** Base64 PNG, optionally as a {@code data:image/png;base64,} URL; at most 200 KB decoded. */
    private String signatureImage;
    /** Must be {@code true}. */
    private Boolean agreed;
    /** Place of signing (a city name), 1..30 characters after NFC normalisation and trimming. */
    private String signPlace;
    /** Emailed 6-digit code (US-119); used for the contract only until US-120. */
    private String otpCode;

    /**
     * Creates a request without a code (CR appendix until US-120).
     *
     * @param signatureImage the signature image
     * @param agreed         the agreement flag
     * @param signPlace      the place of signing
     */
    public CustomerSignRequest(String signatureImage, Boolean agreed, String signPlace) {
        this(signatureImage, agreed, signPlace, null);
    }
}

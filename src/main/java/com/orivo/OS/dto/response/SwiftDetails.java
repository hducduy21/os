package com.orivo.OS.dto.response;

import com.orivo.OS.entity.SwiftSettings;

/**
 * Bank details a customer needs for an international transfer (US-130). Optional values are null when not set.
 *
 * @author Claude Code
 */
public record SwiftDetails(
        String beneficiaryName,
        String beneficiaryAddress,
        String accountNumber,
        String bankName,
        String bankAddress,
        String swiftCode,
        String intermediaryBank,
        String note) {

    /**
     * Maps the stored settings.
     *
     * @param settings the stored row, not null
     * @return the details without who and when
     */
    public static SwiftDetails of(SwiftSettings settings) {
        return new SwiftDetails(settings.getBeneficiaryName(), settings.getBeneficiaryAddress(),
                settings.getAccountNumber(), settings.getBankName(), settings.getBankAddress(),
                settings.getSwiftCode(), settings.getIntermediaryBank(), settings.getNote());
    }
}

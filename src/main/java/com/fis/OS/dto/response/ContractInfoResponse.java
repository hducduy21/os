package com.fis.OS.dto.response;

import com.fis.OS.entity.Contract;
import com.fis.OS.entity.enums.ProjectContractType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Contract record of a project as shown in the project detail (SD-epic-3 §6.2). The storage key is never
 * exposed.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContractInfoResponse {
    /** Contract number, e.g. {@code FP-2026-0001}. */
    private String number;
    private ProjectContractType type;
    /** Date of the latest generation before customer sign; null until the first successful generation. */
    private LocalDate signDate;
    /** Place of signing entered by the customer (US-21); null until signed. */
    private String signPlace;
    private LocalDateTime generatedAt;
    private LocalDateTime signerInfoSubmittedAt;
    /** Signer info snapshot; always null until US-38-BE-2. */
    private ContractSignerResponse signer;

    /**
     * Maps a contract record (signer not mapped yet).
     *
     * @param contract the record, may be null
     * @return the response, or null when there is no record
     */
    public static ContractInfoResponse from(Contract contract) {
        if (contract == null) {
            return null;
        }
        return ContractInfoResponse.builder()
                .number(contract.getContractNumber())
                .type(contract.getContractType())
                .signDate(contract.getSignDate())
                .signPlace(contract.getSignPlace())
                .generatedAt(contract.getGeneratedAt())
                .signerInfoSubmittedAt(contract.getSignerInfoSubmittedAt())
                .signer(null)
                .build();
    }
}

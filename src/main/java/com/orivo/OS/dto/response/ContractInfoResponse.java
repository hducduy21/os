package com.orivo.OS.dto.response;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.ProjectContractType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.Instant;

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
    /** Document version; +1 per regeneration (US-116). The admin sends it back when verifying the identity. */
    private int revision;
    /** Date of the latest generation before customer sign; null until the first successful generation. */
    private LocalDate signDate;
    /** Place of signing entered by the customer (US-21); null until signed. */
    private String signPlace;
    private Instant generatedAt;
    private Instant signerInfoSubmittedAt;
    /** Signer info snapshot of the last successful regeneration (US-38); null until then. */
    private ContractSignerResponse signer;

    /**
     * Maps a contract record, including the signer snapshot ({@code contracts.signer_info}). Only returned in
     * the project detail, which is restricted to the owner and ADMIN.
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
                .revision(contract.getRevision())
                .signDate(contract.getSignDate())
                .signPlace(contract.getSignPlace())
                .generatedAt(AppTime.toInstant(contract.getGeneratedAt()))
                .signerInfoSubmittedAt(AppTime.toInstant(contract.getSignerInfoSubmittedAt()))
                .signer(toSigner(contract.getSignerInfo()))
                .build();
    }

    private static ContractSignerResponse toSigner(SignerInfo signer) {
        if (signer == null) {
            return null;
        }
        return ContractSignerResponse.builder()
                .name(signer.getName())
                .idType(signer.getIdType() != null ? signer.getIdType().name() : null)
                .idTitle(signer.getIdType() != null ? signer.getIdType().title() : null)
                .idNumber(signer.getIdNumber())
                .phone(signer.getPhone())
                .email(signer.getEmail())
                .address(signer.getAddress())
                .build();
    }
}

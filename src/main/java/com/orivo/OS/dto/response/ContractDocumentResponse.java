package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.ContractDocumentStatus;
import com.orivo.OS.entity.enums.ContractDocumentType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * One entry of {@code GET /api/projects/{id}/contract-documents} (US-61, SD-epic-6 §4.1): the main contract or a
 * CR appendix with its derived signing status. Never carries a storage key or URL; the PDF is read through the
 * existing contract / appendix endpoints.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContractDocumentResponse {
    private ContractDocumentType type;
    /** Set for appendices only. */
    private UUID changeRequestId;
    /** Contract number ({@code FP-2026-0001}) or CR code ({@code CR-01}). */
    private String code;
    /** Null for the contract; the CR title for an appendix. */
    private String title;
    private ContractDocumentStatus status;
    private Instant generatedAt;
    private Instant customerSignedAt;
    private Instant identityVerifiedAt;
    private Instant orivoSignedAt;
}

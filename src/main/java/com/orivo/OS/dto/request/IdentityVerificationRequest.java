package com.orivo.OS.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Body of the admin's identity verification of a contract (US-116) or a CR appendix (US-117). Rules are applied by
 * {@link com.orivo.OS.service.IdentityVerificationInput}. The note is never part of {@code toString}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "note")
public class IdentityVerificationRequest {

    /** Name of an {@link com.orivo.OS.entity.enums.IdentityVerificationMethod}; a string so a wrong value is a field error. */
    private String method;

    /** How the identity was verified; required, <= 1000 code points after trimming; shown to admins only. */
    private String note;

    /** The document revision the admin had on screen ({@code ProjectDetail.contract.revision} or
     * {@code ChangeRequestDetail.appendixRevision}). */
    private Integer documentRevision;
}

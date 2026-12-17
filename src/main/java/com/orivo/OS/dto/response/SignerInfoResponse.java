package com.orivo.OS.dto.response;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.SignerIdType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.Instant;

/**
 * Signer info saved on the caller's own profile (US-38, {@code GET /api/users/me}), used to prefill the
 * contract side panel. Never part of admin or client lists. {@code idTitle} is derived from {@code idType}.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "idNumber")
public class SignerInfoResponse {
    private String name;
    private SignerIdType idType;
    /** Display title of the ID type, e.g. "ID number"; null when no type is stored. */
    private String idTitle;
    private String idNumber;
    private String phone;
    private String email;
    private String address;
    /** When these values were last submitted. */
    private Instant updatedAt;

    /**
     * Maps the stored value object.
     *
     * @param signerInfo the stored signer info, may be null
     * @return the response, or null when nothing is stored
     */
    public static SignerInfoResponse from(SignerInfo signerInfo) {
        if (signerInfo == null) {
            return null;
        }
        SignerIdType idType = signerInfo.getIdType();
        return SignerInfoResponse.builder()
                .name(signerInfo.getName())
                .idType(idType)
                .idTitle(idType != null ? idType.title() : null)
                .idNumber(signerInfo.getIdNumber())
                .phone(signerInfo.getPhone())
                .email(signerInfo.getEmail())
                .address(signerInfo.getAddress())
                .updatedAt(AppTime.toInstant(signerInfo.getUpdatedAt()))
                .build();
    }
}

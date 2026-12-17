package com.orivo.OS.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Signer information submitted by the project owner to regenerate the contract (US-38,
 * {@code POST /api/projects/{id}/contract/regenerate}). All fields are required; rules are applied by
 * {@link com.orivo.OS.service.SignerInfoValidator} (SD-epic-3 §13). {@code idType} is kept as text so an unknown
 * type is reported as a field error instead of a malformed body. The ID number is never part of {@code toString}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "idNumber")
public class SignerInfoRequest {
    private String name;
    /** {@code CCCD}, {@code PASSPORT} or {@code OTHER}. */
    private String idType;
    private String idNumber;
    private String phone;
    private String email;
    private String address;
}

package com.fis.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Signer info snapshot of a contract (nested in {@link ContractInfoResponse#getSigner()}). Always null until
 * US-38-BE-2 maps {@code contracts.signer_info}.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "idNumber")
public class ContractSignerResponse {
    private String name;
    /** ID type ({@code CCCD}, {@code PASSPORT}, {@code OTHER}). */
    private String idType;
    /** Display title of the ID type, e.g. "ID number". */
    private String idTitle;
    private String idNumber;
    private String phone;
    private String email;
    private String address;
}

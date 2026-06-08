package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.Setter;

/**
 * Request body for the customer registration endpoint.
 *
 * @author Claude Code
 */
@Getter
@Setter
public class RegisterRequest {

    private String email;
    private String password;
    private String fullName;
    private String phone;
    private String companyName;

    /**
     * Must be {@code true} — the user explicitly agrees to the Personal Data Processing Policy
     * (Nghị định 13/2023/NĐ-CP) before an account can be created.
     */
    private boolean privacyPolicyAccepted;
}

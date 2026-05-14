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
}

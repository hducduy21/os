package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.Setter;

/**
 * Request body for the login endpoint.
 *
 * @author Claude Code
 */
@Getter
@Setter
public class LoginRequest {

    private String email;
    private String password;
}

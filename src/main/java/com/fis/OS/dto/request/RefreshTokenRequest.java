package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.Setter;

/**
 * Request body carrying a refresh token for token rotation or logout.
 *
 * @author Claude Code
 */
@Getter
@Setter
public class RefreshTokenRequest {

    private String refreshToken;
}

package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for updating a user's basic profile information.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateProfileRequest {

    private String fullName;
    private String phone;
    private String companyName;
    private String displayTitle;
}

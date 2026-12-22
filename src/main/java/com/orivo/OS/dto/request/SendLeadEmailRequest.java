package com.orivo.OS.dto.request;

import com.orivo.OS.entity.enums.EmailLanguage;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Optional body of the lead email endpoint (US-104).
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class SendLeadEmailRequest {

    /** Email language; null counts as {@link EmailLanguage#DEFAULT}. */
    private EmailLanguage language;
}

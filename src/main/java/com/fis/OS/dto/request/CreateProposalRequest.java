package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for an admin submitting a new design proposal to a project.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class CreateProposalRequest {

    /** Optional admin note describing the proposal. */
    private String note;

    /** URL to the design preview (e.g. Figma, PDF). */
    private String previewUrl;
}

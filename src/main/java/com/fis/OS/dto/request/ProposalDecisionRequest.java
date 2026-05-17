package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for a customer approving or requesting revision on a proposal.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class ProposalDecisionRequest {

    /** "approve" or "revise" */
    private String decision;

    /** Optional comment from the customer explaining the decision. */
    private String comment;
}

package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload for adding a comment to a proposal.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class AddCommentRequest {

    private String text;
}

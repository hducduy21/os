package com.fis.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response payload for a single comment on a proposal.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProposalCommentResponse {

    private java.util.UUID id;
    private String authorName;

    /** The author's role as a string (e.g. "ADMIN" or "CUSTOMER"). */
    private String authorRole;

    private String text;
    private LocalDateTime createdAt;
}

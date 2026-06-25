package com.fis.OS.dto.response;

import com.fis.OS.entity.enums.ProposalStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response payload for a design proposal.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProposalResponse {

    private java.util.UUID id;
    private Integer version;
    private ProposalStatus status;
    private String previewUrl;
    private String note;
    private String uploadedByName;
    private LocalDateTime createdAt;
}

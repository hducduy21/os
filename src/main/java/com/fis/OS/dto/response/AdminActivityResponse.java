package com.fis.OS.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response payload for a single activity entry on the admin dashboard's global activity feed.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminActivityResponse {

    private java.util.UUID id;
    private String actorName;
    private String projectName;
    private String action;
    private LocalDateTime createdAt;
}

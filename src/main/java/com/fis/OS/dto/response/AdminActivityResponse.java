package com.fis.OS.dto.response;

import com.fis.OS.entity.ActivityFieldChange;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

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

    /** Fields changed by the admin project update, with old and new values; null for every other activity. */
    private List<ActivityFieldChange> changes;

    private LocalDateTime createdAt;
}

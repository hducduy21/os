package com.fis.OS.dto.response;

import com.fis.OS.entity.enums.NotificationKind;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response payload for a single in-app notification.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationResponse {

    private java.util.UUID id;
    private String title;
    private String body;
    private NotificationKind kind;
    private String projectName;
    /** Project the notification refers to, or null when not project-specific. */
    private java.util.UUID projectId;
    private boolean read;
    private LocalDateTime createdAt;
}

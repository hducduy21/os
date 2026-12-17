package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.NotificationKind;
import com.orivo.OS.entity.enums.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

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
    /** Event type (SD-epic-5 §3); null on older rows or for a type this build does not know. */
    private NotificationType type;
    /** Event parameters as strings; null on older rows. */
    private Map<String, String> params;
    /** Invoice the notification refers to, or null. */
    private java.util.UUID invoiceId;
    /** Project code, or null. */
    private String projectCode;
    /** Customer (project owner) name, or null. */
    private String customerName;
    private boolean read;
    private Instant createdAt;
}

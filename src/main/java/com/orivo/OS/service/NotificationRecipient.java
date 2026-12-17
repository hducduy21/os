package com.orivo.OS.service;

import com.orivo.OS.entity.enums.UserStatus;

import java.util.UUID;

/**
 * A resolved recipient of a notification, captured as plain values (SD-epic-5 §7).
 *
 * @param userId   the user id
 * @param fullName the display name; may be null
 * @param status   the account status; may be null
 * @author Claude Code
 */
public record NotificationRecipient(UUID userId, String fullName, UserStatus status) {
}

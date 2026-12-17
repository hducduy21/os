package com.orivo.OS.service;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.NotificationAudience;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Resolves the recipients of a {@link NotificationType} (SD-epic-5 §3, §7): {@code OWNER} -> the project owner
 * (any account status: in-app rows are always kept); {@code ADMINS} -> every ACTIVE admin except the actor,
 * deduplicated by id. Runs in its own read-only transaction (called after the producer's commit).
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecipientResolver {

    private final UserRepository userRepository;

    /**
     * Returns the recipients of one type of an event.
     *
     * @param type        the notification type
     * @param subject     the event's project snapshot
     * @param actorUserId the user who caused the event (excluded from admin recipients); may be null
     * @return the recipients in a stable order; empty when there is nobody (never an error)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<NotificationRecipient> resolve(NotificationType type, NotificationSubject subject, UUID actorUserId) {
        log.info("resolve - start: type={}", type);
        List<NotificationRecipient> result;
        if (type.audience() == NotificationAudience.OWNER) {
            result = subject == null || subject.owner() == null ? List.of() : List.of(subject.owner());
        } else {
            Map<UUID, NotificationRecipient> admins = new LinkedHashMap<>();
            for (User admin : userRepository.findByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE)) {
                if (admin.getId() != null && !admin.getId().equals(actorUserId)) {
                    admins.putIfAbsent(admin.getId(),
                            new NotificationRecipient(admin.getId(), admin.getFullName(), admin.getStatus()));
                }
            }
            result = List.copyOf(admins.values());
        }
        log.info("resolve - end: type={} recipients={}", type, result.size());
        return result;
    }
}

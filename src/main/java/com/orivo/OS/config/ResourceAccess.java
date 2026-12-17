package com.orivo.OS.config;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ChatChannelMemberRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.NotificationRepository;
import com.orivo.OS.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * SpEL helper exposing per-resource ownership checks for {@code @PreAuthorize} expressions.
 * Path-based rules in {@link SecurityConfig} and {@code hasRole(...)} can only express
 * coarse-grained access; this bean answers the finer-grained "does this resource belong
 * to the caller" question that drives functional (method-level) authorization.
 *
 * @author Claude Code
 */
@Component("resourceAccess")
@RequiredArgsConstructor
public class ResourceAccess {

    private final ProjectRepository projectRepository;
    private final InvoiceRepository invoiceRepository;
    private final ChatChannelMemberRepository channelMemberRepository;
    private final NotificationRepository notificationRepository;
    private final ChangeRequestRepository changeRequestRepository;

    /**
     * True if the caller is an admin, or the customer who owns the given project.
     *
     * @param projectId      the project ID
     * @param authentication the current authentication
     * @return whether access is allowed
     */
    public boolean canAccessProject(UUID projectId, Authentication authentication) {
        User user = principal(authentication);
        if (user == null) return false;
        if (user.getRole() == Role.ADMIN) return true;
        return projectRepository.findById(projectId)
                .map(project -> project.getCustomer().getId().equals(user.getId()))
                .orElse(false);
    }

    /**
     * True if the caller is an admin, or the customer who owns the project of the given Change Request
     * (SD-epic-4-change-request §8). An unknown CR is allowed for admins (the service answers 404
     * {@code CHANGE_REQUEST_NOT_FOUND}) and denied for customers (403, no enumeration).
     *
     * @param crId           the Change Request ID
     * @param authentication the current authentication
     * @return whether access is allowed
     */
    public boolean canAccessChangeRequest(UUID crId, Authentication authentication) {
        User user = principal(authentication);
        if (user == null) return false;
        if (user.getRole() == Role.ADMIN) return true;
        if (crId == null) return false;
        return changeRequestRepository.findById(crId)
                .map(cr -> cr.getProject() != null && cr.getProject().getCustomer() != null
                        && user.getId().equals(cr.getProject().getCustomer().getId()))
                .orElse(false);
    }

    /**
     * True if the caller is the customer who owns the project the invoice belongs to.
     *
     * @param invoiceId      the invoice ID
     * @param authentication the current authentication
     * @return whether access is allowed
     */
    public boolean isInvoiceOwner(UUID invoiceId, Authentication authentication) {
        User user = principal(authentication);
        if (user == null) return false;
        return invoiceRepository.findById(invoiceId)
                .map(invoice -> invoice.getProject().getCustomer().getId().equals(user.getId()))
                .orElse(false);
    }

    /**
     * True if the caller is a member of the given chat channel.
     *
     * @param channelId      the chat channel ID
     * @param authentication the current authentication
     * @return whether access is allowed
     */
    public boolean isChannelMember(UUID channelId, Authentication authentication) {
        User user = principal(authentication);
        if (user == null) return false;
        return channelMemberRepository.existsByChannelIdAndUserEmail(channelId, user.getEmail());
    }

    /**
     * True if the caller owns the given notification.
     *
     * @param notificationId the notification ID
     * @param authentication the current authentication
     * @return whether access is allowed
     */
    public boolean isNotificationOwner(UUID notificationId, Authentication authentication) {
        User user = principal(authentication);
        if (user == null) return false;
        return notificationRepository.findById(notificationId)
                .map(notification -> notification.getUser().getId().equals(user.getId()))
                .orElse(false);
    }

    private User principal(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            return null;
        }
        return user;
    }
}

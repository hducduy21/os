package com.orivo.OS.service;

import com.orivo.OS.entity.enums.Role;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Role of the current caller, read from the security context (no query). Used where one response serves customers and
 * admins but some fields are for admins only.
 *
 * @author Claude Code
 */
public final class CallerRole {

    private CallerRole() {
    }

    /**
     * Tells whether the caller is an admin.
     *
     * @return true for the admin role; false for customers and without an authentication
     */
    public static boolean isAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ("ROLE_" + Role.ADMIN.name()).equals(authority.getAuthority()));
    }
}

package com.orivo.OS.service;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * The only place that decides whether a user account may be used (SD-epic-1 §2, US-4).
 * Applied on login (password and Google), on every authenticated HTTP request, on STOMP CONNECT
 * and on refresh (US-5). Admins are not exempt.
 * <ul>
 *   <li>{@code BANNED} -> {@link ErrorCode#ACCOUNT_BANNED} (403)</li>
 *   <li>any other status that is not {@code ACTIVE} (incl. null) -> {@link ErrorCode#ACCOUNT_DISABLED} (403)</li>
 * </ul>
 *
 * @author Claude Code
 */
@Component
@Slf4j
public class UserStatusPolicy {

    /**
     * Checks the status of an already-loaded user; never queries the database.
     *
     * @param user the user to check (must not be null)
     * @throws AppException {@code ACCOUNT_BANNED} when the user is banned,
     *                      {@code ACCOUNT_DISABLED} when the user is not active
     * @author Claude Code
     */
    public void check(User user) {
        log.debug("check - start");
        UserStatus status = user.getStatus();
        if (status == UserStatus.BANNED) {
            log.info("check - rejected userId={} status=BANNED", user.getId());
            throw new AppException(ErrorCode.ACCOUNT_BANNED);
        }
        if (status != UserStatus.ACTIVE) {
            log.info("check - rejected userId={} status={}", user.getId(), status);
            throw new AppException(ErrorCode.ACCOUNT_DISABLED);
        }
        log.debug("check - end");
    }
}

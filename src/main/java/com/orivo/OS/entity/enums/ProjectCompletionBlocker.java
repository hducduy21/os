package com.orivo.OS.entity.enums;

import com.orivo.OS.exception.ErrorCode;
import lombok.Getter;

/**
 * Why an admin cannot complete a project yet (US-123, SD-epic-13 §3.4), with the error returned when the action is
 * called anyway.
 *
 * @author Claude Code
 */
@Getter
public enum ProjectCompletionBlocker {
    NOT_ACTIVE(ErrorCode.INVALID_PROJECT_STATUS),
    NOT_AT_HANDOVER(ErrorCode.INVALID_STEP),
    /** Continuous projects are completed at BUILD (US-141). */
    NOT_AT_BUILD(ErrorCode.INVALID_STEP),
    BALANCE_NOT_ISSUED(ErrorCode.FINAL_BALANCE_NOT_ISSUED),
    TRANSFER_NOT_CONFIRMED(ErrorCode.TRANSFER_NOT_CONFIRMED),
    INVOICES_NOT_PAID(ErrorCode.PROJECT_INVOICES_NOT_PAID);

    private final ErrorCode errorCode;

    ProjectCompletionBlocker(ErrorCode errorCode) {
        this.errorCode = errorCode;
    }
}

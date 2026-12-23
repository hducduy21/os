package com.orivo.OS.exception;

import lombok.Getter;

/**
 * 400 {@link ErrorCode#SIGN_CODE_INVALID}: a wrong signing code was entered (US-119). Never carries the code.
 *
 * @author Claude Code
 */
@Getter
public class SignCodeInvalidException extends AppException {

    private final int attemptsLeft;

    /**
     * Creates the exception.
     *
     * @param attemptsLeft wrong tries left; 0 = the code is void now
     */
    public SignCodeInvalidException(int attemptsLeft) {
        super(ErrorCode.SIGN_CODE_INVALID);
        this.attemptsLeft = attemptsLeft;
    }
}

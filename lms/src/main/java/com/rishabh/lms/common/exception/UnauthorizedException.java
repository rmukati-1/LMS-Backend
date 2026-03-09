package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 401 Unauthorized ─────────────────────────────────
public class UnauthorizedException extends AppException {
    public UnauthorizedException(String message) {
        super(message, ErrorCode.INVALID_CREDENTIALS, 401);
    }

    public UnauthorizedException(String message, ErrorCode code) {
        super(message, code, 401);
    }
}

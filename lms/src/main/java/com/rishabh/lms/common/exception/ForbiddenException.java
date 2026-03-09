package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 403 Forbidden ────────────────────────────────────
public class ForbiddenException extends AppException {
    public ForbiddenException(String message) {
        super(message, ErrorCode.FORBIDDEN, 403);
    }
}

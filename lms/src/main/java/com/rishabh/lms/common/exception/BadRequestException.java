package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 400 Bad Request ───────────────────────────────────
public class BadRequestException extends AppException {
    public BadRequestException(String message) {
        super(message, ErrorCode.VALIDATION_FAILED, 400);
    }
}

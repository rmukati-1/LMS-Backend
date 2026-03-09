package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 422 Validation ───────────────────────────────────
public class ValidationException extends AppException {
    public ValidationException(String message) {
        super(message, ErrorCode.VALIDATION_FAILED, 422);
    }
}

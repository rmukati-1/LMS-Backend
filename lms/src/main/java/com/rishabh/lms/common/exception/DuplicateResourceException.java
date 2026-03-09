package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 409 Conflict ─────────────────────────────────────
public class DuplicateResourceException extends AppException {
    public DuplicateResourceException(String message) {
        super(message, ErrorCode.ALREADY_EXISTS, 409);
    }

    public DuplicateResourceException(String message, ErrorCode code) {
        super(message, code, 409);
    }
}

package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 503 Service Unavailable ──────────────────────────
public class ServiceUnavailableException extends AppException {
    public ServiceUnavailableException(String message) {
        super(message, ErrorCode.AI_UNAVAILABLE, 503);
    }
}

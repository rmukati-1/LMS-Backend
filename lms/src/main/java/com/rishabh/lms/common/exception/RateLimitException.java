package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 429 Rate Limit ───────────────────────────────────
public class RateLimitException extends AppException {

    public RateLimitException(String message) {
        super(message, ErrorCode.RATE_LIMITED, 429);
    }

    public RateLimitException(String message, ErrorCode code) {
        super(message, code, 429);
    }
}

package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 410 Gone (Expired) ───────────────────────────────
public class ExpiredException extends AppException {

    public ExpiredException(String message) {
        super(message, ErrorCode.OTP_EXPIRED, 410);
    }

    public ExpiredException(String message, ErrorCode code) {
        super(message, code, 410);
    }
}

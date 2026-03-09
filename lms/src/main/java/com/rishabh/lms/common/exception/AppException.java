package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── Base ─────────────────────────────────────────────
public class AppException extends RuntimeException {

    private final ErrorCode errorCode;
    private final int statusCode;

    public AppException(String message, ErrorCode errorCode, int statusCode) {
        super(message);
        this.errorCode = errorCode;
        this.statusCode = statusCode;
    }

    public ErrorCode getErrorCode() { return errorCode; }
    public int getStatusCode() { return statusCode; }
}


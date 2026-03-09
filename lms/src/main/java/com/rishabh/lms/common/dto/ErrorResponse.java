package com.rishabh.lms.common.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;

public record ErrorResponse(
        String message,
        String code,
        int status,

        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
        LocalDateTime timestamp
) {
    // Convenience constructor — timestamp auto set
    public ErrorResponse(String message, String code, int status) {
        this(message, code, status, LocalDateTime.now());
    }
}
package com.rishabh.lms.common.exception;

import com.rishabh.lms.common.ErrorCode;

// ── 404 Not Found ────────────────────────────────────
public class ResourceNotFoundException extends AppException {

    public ResourceNotFoundException(String message) {
        super(message, ErrorCode.RESOURCE_NOT_FOUND, 404);
    }

    // Usage: throw new ResourceNotFoundException("Course", 42L)
    // Output message: "Course not found with id: 42"
    public ResourceNotFoundException(String resource, Long id) {
        super(resource + " not found with id: " + id,
                ErrorCode.RESOURCE_NOT_FOUND, 404);
    }
}

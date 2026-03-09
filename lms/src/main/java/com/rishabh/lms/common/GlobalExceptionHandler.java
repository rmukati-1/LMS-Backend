package com.rishabh.lms.common;

import com.rishabh.lms.common.dto.ErrorResponse;
import com.rishabh.lms.common.exception.AppException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // ── Your existing style — AppException base ───────
    @ExceptionHandler(AppException.class)
    public ResponseEntity<ErrorResponse> handleAppException(
            AppException e) {
        return ResponseEntity
                .status(e.getStatusCode())
                .body(new ErrorResponse(
                        e.getMessage(),
                        e.getErrorCode().name(),
                        e.getStatusCode()
                ));
    }

    // ── 400 @Valid annotation failed ──────────────────
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException e) {
        String message = e.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .orElse("Validation failed.");
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(new ErrorResponse(
                        message,
                        ErrorCode.VALIDATION_FAILED.name(),
                        422
                ));
    }

    // ── 400 Missing request parameter ────────────────
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(
            MissingServletRequestParameterException e) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(
                        "Required parameter missing: " + e.getParameterName(),
                        ErrorCode.VALIDATION_FAILED.name(),
                        400
                ));
    }

    // ── 400 Wrong path variable type ─────────────────
    // Example: /courses/abc when id expects Long
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException e) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(
                        "Invalid value for: " + e.getName(),
                        ErrorCode.VALIDATION_FAILED.name(),
                        400
                ));
    }

    // ── 401 Spring Security wrong password ───────────
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials(
            BadCredentialsException e) {
        return ResponseEntity
                .status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse(
                        "Incorrect email or password.",
                        ErrorCode.INVALID_CREDENTIALS.name(),
                        401
                ));
    }

    // ── 401 Spring Security auth failed ──────────────
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(
            AuthenticationException e) {
        return ResponseEntity
                .status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse(
                        "Authentication failed. Please login again.",
                        ErrorCode.TOKEN_INVALID.name(),
                        401
                ));
    }

    // ── 403 Account disabled ─────────────────────────
    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ErrorResponse> handleDisabled(
            DisabledException e) {
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse(
                        "Your account has been disabled.",
                        ErrorCode.ACCOUNT_DISABLED.name(),
                        403
                ));
    }

    // ── 403 Spring Security access denied ────────────
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AccessDeniedException e) {
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse(
                        "You don't have permission to perform this action.",
                        ErrorCode.INSUFFICIENT_ROLE.name(),
                        403
                ));
    }

    // ── Your existing RuntimeException handler ────────
    // Catches anything not handled above
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorResponse> handleRuntimeException(
            RuntimeException e) {
        // Log the real error server side
        log.error("Unhandled RuntimeException [{}]: {}",
                e.getClass().getSimpleName(),
                e.getMessage(),
                e
        );
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse(
                        e.getMessage() != null
                                ? e.getMessage()
                                : "Internal server error",
                        ErrorCode.INTERNAL_ERROR.name(),
                        500
                ));
    }

    // ── Catch all — absolute last resort ─────────────
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneral(
            Exception e) {
        log.error("Unhandled Exception [{}]: {}",
                e.getClass().getSimpleName(),
                e.getMessage(),
                e
        );
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse(
                        "Something went wrong. Please try again later.",
                        ErrorCode.INTERNAL_ERROR.name(),
                        500
                ));
    }
}
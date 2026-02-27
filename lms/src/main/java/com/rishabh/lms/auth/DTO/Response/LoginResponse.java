package com.rishabh.lms.auth.DTO.Response;

public record LoginResponse(
        String accessToken,
        String refreshToken,
        long expiresInSeconds,
        long userId,
        String email,
        String name,
        String role
) {
}

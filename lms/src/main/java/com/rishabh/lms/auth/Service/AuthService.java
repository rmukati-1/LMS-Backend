package com.rishabh.lms.auth.Service;

import com.rishabh.lms.auth.DTO.Request.*;
import com.rishabh.lms.auth.DTO.Response.*;
import com.rishabh.lms.auth.Entity.RefreshToken;
import com.rishabh.lms.auth.Redis.PasswordResetRedisService;
import com.rishabh.lms.common.*;
import com.rishabh.lms.common.exception.DuplicateResourceException;
import com.rishabh.lms.common.exception.ExpiredException;
import com.rishabh.lms.common.exception.RateLimitException;
import com.rishabh.lms.common.exception.ResourceNotFoundException;
import com.rishabh.lms.common.exception.UnauthorizedException;
import com.rishabh.lms.user.User;
import com.rishabh.lms.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {
    private static final int OTP_LENGTH = 6;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final RefreshTokenService refreshTokenService;
    private final PasswordResetRedisService passwordResetRedisService;
    private final EmailService emailService;

    public LoginResponse login(LoginRequest request){
        User user = userRepository.findByEmail(request.email())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No account found with this email."
                ));

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new UnauthorizedException(
                    "Incorrect email or password."
            );
        }

        String accessToken = jwtUtil.generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = jwtUtil.generateRefreshToken(user.getId());

        long refreshExpirationSeconds = 30L * 24 * 60 * 60; // 30 days
        refreshTokenService.save(user, refreshToken, Instant.now().plusSeconds(refreshExpirationSeconds));

        long expiresInSeconds = 15L * 60; // 15 min
        return new LoginResponse(
                accessToken,
                refreshToken,
                expiresInSeconds,
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getRole().name()
        );
    }

    public LoginResponse refresh(RefreshRequest request) {
        String token = request.refreshToken();

        try {
            if (!jwtUtil.isRefreshToken(token)) {
                throw new UnauthorizedException(
                        "Invalid refresh token.",
                        ErrorCode.REFRESH_TOKEN_INVALID
                );
            }
        } catch (UnauthorizedException e) {
            throw e; // re-throw our own exception
        } catch (Exception e) {
            // JwtException from isRefreshToken parsing
            throw new UnauthorizedException(
                    "Invalid or expired refresh token.",
                    ErrorCode.REFRESH_TOKEN_INVALID
            );
        }

        RefreshToken stored = refreshTokenService.findByToken(token)
                .orElseThrow(() -> new UnauthorizedException(
                        "Session not found. Please login again.",
                        ErrorCode.REFRESH_TOKEN_INVALID
                ));

        // 410 — found in DB but expired
        if (!refreshTokenService.isValid(stored)) {
            throw new ExpiredException(
                    "Session expired. Please login again.",
                    ErrorCode.REFRESH_TOKEN_EXPIRED
            );
        }

        // 404 — user deleted after token was issued
        long userId = jwtUtil.getUserIdFromToken(token);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "User not found."
                ));

        refreshTokenService.revokeByToken(token);
        String newAccessToken = jwtUtil.generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        String newRefreshToken = jwtUtil.generateRefreshToken(user.getId());
        long refreshExpirationSeconds = 30L * 24 * 60 * 60;
        refreshTokenService.save(user, newRefreshToken, Instant.now().plusSeconds(refreshExpirationSeconds));

        long expiresInSeconds = 15L * 60;
        return new LoginResponse(
                newAccessToken,
                newRefreshToken,
                expiresInSeconds,
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getRole().name()
        );
    }

    public RegistartionResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new DuplicateResourceException(
                    "This email is already registered."
            );
        }

        User user = User.builder()
                .name(request.name())
                .email(request.email())
                .password(passwordEncoder.encode(request.password()))
                .build();

        User savedUser = userRepository.save(user);

        return new RegistartionResponse(
                savedUser.getId(),
                savedUser.getName(),
                savedUser.getEmail(),
                savedUser.getRole().name()
        );
    }

    public void logout(RefreshRequest request) {
        refreshTokenService.revokeByToken(request.refreshToken());
    }

    public ForgotPasswordResponse forgotPassword(ForgotPasswordRequest request) {
        String email = request.email().trim().toLowerCase();

        if (!passwordResetRedisService.allowOtpRequest(email)) {
            throw new RateLimitException(
                    "Too many OTP requests. Please try again later.",
                    ErrorCode.OTP_RATE_LIMITED
            );
        }

        if (userRepository.existsByEmail(email)) {
            String otp = generateOtp();
            passwordResetRedisService.saveOtp(email, otp);
            emailService.sendOtpEmail(email, otp);
        }
        return new ForgotPasswordResponse(
                "If this email is registered, you will receive a verification code shortly.");
    }

    /**
     * Validates OTP from Redis, creates reset token (15 min TTL), deletes OTP, returns resetToken.
     */
    public VerifyOtpResponse verifyResetOtp(VerifyOtpRequest request) {
        String email = request.email().trim().toLowerCase();
        String storedOtp = passwordResetRedisService.getOtp(email);
        if (storedOtp == null) {
            throw new ExpiredException(
                    "OTP has expired. Please request a new one.",
                    ErrorCode.OTP_EXPIRED
            );
        }

        // 401 — OTP found but wrong value
        if (!storedOtp.equals(request.otp().trim())) {
            throw new UnauthorizedException(
                    "Invalid OTP. Please check and try again.",
                    ErrorCode.OTP_INVALID
            );
        }
        passwordResetRedisService.deleteOtp(email);
        String resetToken = UUID.randomUUID().toString();
        passwordResetRedisService.saveResetToken(resetToken, email);
        return new VerifyOtpResponse(resetToken);
    }

    /**
     * Validates reset token from Redis, updates user password, deletes token.
     */
    public ResetPasswordResponse resetPassword(ResetPasswordRequest request) {
        String email = passwordResetRedisService.getEmailByResetToken(request.resetToken());
        if (email == null) {
            throw new ExpiredException(
                    "Link expired. Please request a new one.",
                    ErrorCode.RESET_TOKEN_EXPIRED
            );
        }
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "User not found."
                ));
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        passwordResetRedisService.deleteResetToken(request.resetToken());
        return new ResetPasswordResponse("Password updated successfully");
    }

    private String generateOtp() {
        int max = (int) Math.pow(10, OTP_LENGTH);
        int value = java.util.concurrent.ThreadLocalRandom.current().nextInt(max);
        return String.format("%0" + OTP_LENGTH + "d", value);
    }
}

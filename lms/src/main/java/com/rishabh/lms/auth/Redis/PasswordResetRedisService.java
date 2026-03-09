package com.rishabh.lms.auth.Redis;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class PasswordResetRedisService {

    private static final String OTP_PREFIX = "otp:reset:";
    private static final String RESET_TOKEN_PREFIX = "reset:token:";
    private static final int OTP_TTL_SECONDS = 10 * 60;   // 10 min
    private static final int RESET_TOKEN_TTL_SECONDS = 15 * 60; // 15 min
    private static final String OTP_RATE_PREFIX = "otp:rate:";
    private static final int OTP_RATE_LIMIT = 5;                 // max 5 OTPs
    private static final int OTP_RATE_WINDOW_MINUTES = 15;       // per 15 minutes

    private final StringRedisTemplate redisTemplate;

    public void saveOtp(String email, String otp) {
        String key = OTP_PREFIX + email;
        redisTemplate.opsForValue().set(key, otp, Duration.ofSeconds(OTP_TTL_SECONDS));
    }

    public String getOtp(String email) {
        String key = OTP_PREFIX + email;
        return redisTemplate.opsForValue().get(key);
    }

    public void deleteOtp(String email) {
        String key = OTP_PREFIX + email;
        redisTemplate.delete(key);
    }

    public void saveResetToken(String resetToken, String email) {
        String key = RESET_TOKEN_PREFIX + resetToken;
        redisTemplate.opsForValue().set(key, email, Duration.ofSeconds(RESET_TOKEN_TTL_SECONDS));
    }

    public String getEmailByResetToken(String resetToken) {
        String key = RESET_TOKEN_PREFIX + resetToken;
        return redisTemplate.opsForValue().get(key);
    }

    public void deleteResetToken(String resetToken) {
        String key = RESET_TOKEN_PREFIX + resetToken;
        redisTemplate.delete(key);
    }

    public boolean allowOtpRequest(String email) {
        String normalizedEmail = email.toLowerCase();
        String key = OTP_RATE_PREFIX + normalizedEmail;

        Long count = redisTemplate.opsForValue().increment(key);
        if (count == null) {
            return false;
        }
        if (count == 1L) {
            redisTemplate.expire(key, Duration.ofMinutes(OTP_RATE_WINDOW_MINUTES));
        }
        return count <= OTP_RATE_LIMIT;
    }
}

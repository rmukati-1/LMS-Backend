package com.rishabh.lms.auth.Service;

import com.rishabh.lms.auth.Entity.RefreshToken;
import com.rishabh.lms.auth.Repository.RefreshTokenRepository;
import com.rishabh.lms.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;

    @Transactional
    public RefreshToken save(User user, String token, Instant expiresAt) {
        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .token(token)
                .expiresAt(expiresAt)
                .createdAt(Instant.now())
                .build();
        return refreshTokenRepository.save(refreshToken);
    }

    public Optional<RefreshToken> findByToken(String token) {
        return refreshTokenRepository.findByToken(token);
    }

    public boolean isValid(RefreshToken refreshToken) {
        return refreshToken != null && refreshToken.getExpiresAt().isAfter(Instant.now());
    }

    @Transactional
    public void revokeByToken(String token) {
        refreshTokenRepository.deleteByToken(token);
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        refreshTokenRepository.deleteByUser_Id(userId);
    }
}

package com.rishabh.lms.auth.Security;

import com.rishabh.lms.auth.Service.JwtUtil;
import com.rishabh.lms.common.ErrorCode;
import com.rishabh.lms.common.dto.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rishabh.lms.user.Role;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class JwtFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        String path = request.getRequestURI();

        // Public auth endpoints: no token required
        if (path != null && path.startsWith("/api/v1/auth/")) {
            filterChain.doFilter(request, response);
            return;
        }

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            sendError(response, 401,
                    ErrorCode.TOKEN_INVALID,
                    "Missing or invalid Authorization header."
            );
            return;
        }

        String token = authHeader.substring(7).trim();
        if (token.isEmpty()) {
            sendError(response, 401,
                    ErrorCode.TOKEN_INVALID,
                    "Empty token."
            );
            return;
        }

        try {
            // Do not accept refresh tokens as access tokens
            if (jwtUtil.isRefreshToken(token)) {
                sendError(response, 401,
                        ErrorCode.TOKEN_EXPIRED,
                        "Refresh token not allowed here."
                );
                return;
            }

            Claims claims = jwtUtil.validateAndGetClaims(token);
            long userId = Long.parseLong(claims.getSubject());
            String email = claims.get("email", String.class);
            String roleStr = claims.get("role", String.class);
            Role role = roleStr != null ? Role.valueOf(roleStr) : Role.STUDENT;

            JwtPrincipal principal = new JwtPrincipal(userId, email, role);
            List<SimpleGrantedAuthority> authorities = Stream.of(role)
                    .map(r -> new SimpleGrantedAuthority("ROLE_" + r.name()))
                    .toList();

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, authorities);
            SecurityContextHolder.getContext().setAuthentication(authentication);

            filterChain.doFilter(request, response);
        } catch (ExpiredJwtException e) {
            // Token expired — iOS will refresh and retry
            sendError(response, 401,
                    ErrorCode.TOKEN_EXPIRED,
                    "Access token expired."
            );

        } catch (JwtException e) {
            // Token invalid/tampered — iOS will force logout
            sendError(response, 401,
                    ErrorCode.TOKEN_INVALID,
                    "Invalid token. Please login again."
            );
        }
    }

    private void sendError(
            HttpServletResponse response,
            int status,
            ErrorCode code,
            String message) {
        try {
            response.setStatus(status);
            response.setContentType("application/json");
            response.getWriter().write(
                    objectMapper.writeValueAsString(
                            new ErrorResponse(message, code.name(), status)
                    )
            );
        } catch (Exception e) {
          //  log.error("Failed to write error response", e);
        }
    }
}

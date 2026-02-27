package com.rishabh.lms.auth.Security;

import com.rishabh.lms.user.Role;

/**
 * Represents the authenticated user from a valid JWT. Used as SecurityContext principal.
 */
public record JwtPrincipal(long userId, String email, Role role) {}

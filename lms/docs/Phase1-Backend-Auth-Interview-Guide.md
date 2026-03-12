## EduTrack AI – Phase 1 Backend Interview Guide

This guide summarizes the **Phase 1 backend** (authentication + forgot password) so you can explain it clearly in interviews, from basics to advanced topics.  
For full deep-dive details, see `LMS-Auth-And-Forgot-Password-Book.md`.

---

### 1. High‑level story (2–3 minute overview)

- **Tech stack**: Java 17, Spring Boot 4, Spring Security, Spring Data JPA, MySQL, Redis, Flyway, Spring Mail, JWT (jjwt).
- **What the backend does in Phase 1**:
  - User registration and login.
  - JWT authentication with **access + refresh tokens**.
  - Secure refresh & logout with refresh token revocation.
  - Forgot password flow using **OTP + reset token** stored in Redis.
  - Centralized error handling with a consistent JSON `ErrorResponse`.
- **Why this is “production style”**:
  - Schema is versioned with Flyway.
  - Tokens are short‑lived and revocable.
  - OTP / reset state lives in Redis with TTL and rate limiting.
  - Errors are typed (`ErrorCode`) and mapped to proper HTTP statuses.

You should be able to explain this without code first, then dive into details when asked.

---

### 2. Application startup and configuration

**Code you mention**: `LmsBackendApplication`, `application.properties`, Flyway, Redis, Mail.

- `@SpringBootApplication` on `LmsBackendApplication`:
  - Enables **component scanning** (`@Component`, `@Service`, `@Repository`, `@RestController`).
  - Enables auto‑configuration (DataSource, JPA, Redis, Mail, etc.).
- `application.properties`:
  - Configures MySQL (`spring.datasource.*`), JPA (`spring.jpa.*`), Flyway, Redis, Mail, and JWT properties (`jwt.secret`, expiry).
- **Flyway**:
  - Runs at startup, applies migrations in `db/migration`:
    - `V1__init.sql` → `users` table.
    - `V2__create_refresh_tokens_table.sql` → `refresh_tokens` table.
  - Benefit: reproducible schema, easy to evolve, safe for production.
  - Alternative: Hibernate `ddl-auto=update` (easy for prototypes, but risky in prod because schema changes are not versioned).

**Interview soundbite**  
> “On startup, Spring Boot auto‑configures MySQL, Redis, and Mail, then Flyway runs migrations so the DB schema is always in sync with the code. I avoid `ddl-auto=update` in favor of versioned migrations.”

---

### 3. User model, repositories, and why JPA

**Code you mention**: `User` entity, `UserRepository`.

- `User` JPA entity matches `users` table:
  - Fields: `id`, `name`, `email` (unique), `password` (BCrypt hash), `role` (enum: STUDENT/INSTRUCTOR/ADMIN), `avatarUrl`, `createdAt`.
  - `@PrePersist` sets `createdAt` and default `role=STUDENT`.
- `UserRepository extends JpaRepository<User, Long>`:
  - Custom methods: `findByEmail`, `existsByEmail`.
  - JPA generates SQL; we don’t write manual queries for simple operations.

**Why this approach**  
- JPA + Spring Data give you:
  - Less boilerplate (`save`, `findById`, pagination, sorting).
  - Type safety around entities and relationships.
- Alternatives:
  - MyBatis or raw JDBC for more control over SQL.
  - Trade‑off: more control vs more boilerplate and harder refactors.

---

### 4. JWT design (access + refresh)

**Code you mention**: `JwtUtil`, `RefreshToken` entity, `RefreshTokenService`.

- **Access token**:
  - Short‑lived (e.g. 15 minutes).
  - Contains claims: `sub` (user id), `email`, `role`, `exp`.
  - Sent in `Authorization: Bearer <token>` for each request to protected APIs.
- **Refresh token**:
  - Long‑lived (e.g. 30 days).
  - Stored in DB (`refresh_tokens`) so you can revoke it.
  - Only sent to `/auth/refresh` to rotate a new access + refresh token pair.

Why two tokens?

- Access token can be **stateless** and short‑lived → good for performance and security.
- Refresh token is **stateful** and revocable → you can log users out, handle compromised tokens.
- Alternatives:
  - Single long‑lived session token in DB (simpler, but more DB hits).
  - Pure stateless JWT with no refresh token (simpler, but you must accept longer expiry or force frequent logins).

**Interview soundbite**  
> “I use short‑lived access tokens for performance and a DB‑backed refresh token to support rotation and revocation. That balances UX and security and scales horizontally because any instance can validate a JWT.”

---

### 5. SecurityConfig and JwtFilter

**Code you mention**: `SecurityConfig`, `JwtFilter`, `JwtPrincipal`.

- `SecurityConfig`:
  - Disables `csrf`, `httpBasic`, and `formLogin` (we’re building an API, not a form login web app).
  - Authorizes:
    - `/api/v1/auth/**` → `permitAll()`.
    - `/api/v1/**` → `authenticated()`.
    - Other paths → as needed.
  - Registers `JwtFilter` with `.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)`.

- `JwtFilter extends OncePerRequestFilter`:
  - Skips `/api/v1/auth/**` (no token required).
  - Reads `Authorization` header, validates `Bearer <accessToken>`.
  - Rejects refresh tokens on normal endpoints (`isRefreshToken` check).
  - On success:
    - Builds `JwtPrincipal(userId, email, role)`.
    - Creates `UsernamePasswordAuthenticationToken` with `ROLE_<role>`.
    - Sets it into `SecurityContextHolder`, so controllers can use `@AuthenticationPrincipal`.
  - On failure:
    - Writes a JSON `ErrorResponse` directly from the filter with proper HTTP status and `ErrorCode` (e.g. `TOKEN_EXPIRED`).

Why a custom filter?

- Gives full control over **how** JWT is read and validated.
- You can encode custom error codes and keep the API fully JSON‑based.
- Alternatives:
  - Use Spring Security’s built‑in JWT support (`oauth2-resource-server`), but you lose some control over error format unless you customize it.

Scaling:

- JWT validation is pure CPU + secret; no DB hit per request.
- All instances can validate the same token as long as they share the `jwt.secret` → easy horizontal scaling.

---

### 6. AuthService flows (register, login, refresh, logout)

**Key methods**: `register`, `login`, `refresh`, `logout`.

- **Register**:
  - Validate email not already used (`existsByEmail`).
  - Hash password with `BCryptPasswordEncoder`.
  - Save user with default `role=STUDENT`.
  - Return a response DTO (we intentionally don’t log the user in automatically here).

- **Login**:
  - Load user by email.
  - Compare password with `passwordEncoder.matches`.
  - On success:
    - Generate access + refresh tokens.
    - Persist refresh token with expiry in `refresh_tokens`.
    - Return tokens and some basic profile info.
  - On failure:
    - Throw `UnauthorizedException` with `ErrorCode.INVALID_CREDENTIALS`.

- **Refresh**:
  - Verify the token is actually a refresh token (`jwtUtil.isRefreshToken`).
  - Check DB:
    - If not found → `REFRESH_TOKEN_INVALID`.
    - If expired (via `expires_at`) → `REFRESH_TOKEN_EXPIRED`.
  - If valid:
    - Revoke old token.
    - Issue new access + refresh tokens.
    - Save new refresh token.

- **Logout**:
  - Simply delete/revoke the refresh token in DB for that session.

**Interview points**

- You can talk about **token rotation**: every refresh invalidates the old token.
- You can talk about why you **store refresh tokens in DB**:
  - So you can revoke them on logout or when suspicious.
  - Alternative is stateless refresh tokens (store nothing) but you lose fine‑grained revocation.

---

### 7. Forgot password with Redis (OTP + reset token)

**Code you mention**: `PasswordResetRedisService`, `EmailService`, `AuthService.forgotPassword`, `verifyResetOtp`, `resetPassword`.

Flow:

1. **Forgot password**:
   - Input: email.
   - If user exists:
     - Generate a 6‑digit OTP.
     - Store in Redis as `otp:reset:<email>` with TTL 10 minutes.
     - Send OTP email using `EmailService` (Mailtrap in dev).
   - Always return a generic success message (“If this email is registered…”) to avoid email enumeration.

2. **Verify OTP**:
   - Read OTP from Redis.
   - If missing → `OTP_EXPIRED` (HTTP 410).
   - If wrong → `OTP_INVALID` (HTTP 401).
   - On success:
     - Delete the OTP key (one‑time use).
     - Generate `resetToken` (UUID).
     - Store in Redis as `reset:token:<token> → email` with TTL 15 minutes.
     - Return reset token to client.

3. **Reset password**:
   - Input: `resetToken`, `newPassword`.
   - Lookup email in Redis by token.
   - If missing → `RESET_TOKEN_EXPIRED` (HTTP 410).
   - Load user by email.
   - Hash new password, save user, delete reset token.

Why Redis?

- **Short‑lived** data (OTP, reset tokens) with built‑in TTL.
- High throughput; no need for a separate “OTP table” cleanup job.
- Alternatives:
  - Store OTPs / tokens in MySQL (more auditing, but slower, and you need cron jobs to clean up).

Rate limiting:

- Each `forgot-password` call increments `otp:rate:<email>` with TTL 15 minutes.
- If count > 5 → throw `RateLimitException` with `OTP_RATE_LIMITED` (429).
- Prevents abuse and spam.

---

### 8. Error handling and ErrorCode

**Code you mention**: `ErrorCode` enum, `AppException` and its subclasses, `GlobalExceptionHandler`, `ErrorResponse`.

- `ErrorCode` enumerates all backend error types:
  - `INVALID_CREDENTIALS`, `TOKEN_EXPIRED`, `TOKEN_INVALID`, `OTP_EXPIRED`, `OTP_INVALID`, `OTP_RATE_LIMITED`, `RESET_TOKEN_EXPIRED`, `REFRESH_TOKEN_EXPIRED`, `INTERNAL_ERROR`, etc.
- `AppException`:
  - Base class with `message`, `ErrorCode`, and `statusCode`.
  - Specialized subclasses: `UnauthorizedException`, `ExpiredException`, `RateLimitException`, `ResourceNotFoundException`, etc.
- `GlobalExceptionHandler`:
  - `@RestControllerAdvice` plus `@ExceptionHandler` methods.
  - Converts all exceptions into `ErrorResponse(message, code, status, timestamp)` with the correct HTTP status.

Why this is good:

- Frontend can **reliably** map `code` → correct banner/message/behavior.
- Easier to log, search, and alert based on `ErrorCode`.
- Alternatives:
  - Return plain strings with 500 for everything (hard to debug, bad UX).

---

### 9. Scaling and production considerations

Points you can mention:

- **Horizontal scaling**:
  - Access tokens are JWTs, so any instance can validate them.
  - State lives in MySQL (users, refresh tokens) and Redis (OTP, reset tokens).
- **Security**:
  - BCrypt for passwords (slow hash, good against brute force).
  - Short expiry for access tokens; rotation for refresh tokens.
  - Rate limiting on OTP to stop abuse.
- **Resilience**:
  - Email failures don’t crash the API (exceptions caught in `EmailService` and/or handled by GlobalExceptionHandler).
  - Redis outage is surfaced as proper error messages.

---

### 10. Typical interview questions and how you answer

**Q: Why did you choose JWT over server sessions?**  
**A:** Because JWT access tokens are stateless and cheap to validate, so any instance can handle a request without DB lookups. That’s great for scaling. I still store refresh tokens in the DB so I can revoke sessions and rotate tokens securely.

**Q: Why store OTP/reset token in Redis instead of MySQL?**  
**A:** OTPs and reset tokens are short‑lived and high‑churn. Redis gives me TTL out of the box, high throughput, and I don’t need background jobs to clean up old rows. For long‑lived, auditable data I use MySQL.

**Q: How do you prevent brute force or abuse on forgot-password?**  
**A:** I added a per‑email rate limiter in Redis (`otp:rate:<email>`). Each request increments a counter with a 15‑minute TTL, and if it exceeds 5 I return `OTP_RATE_LIMITED` with HTTP 429.

**Q: How would you scale this system if traffic grows 10x?**  
**A:**  
- Horizontally scale the Spring Boot instances behind a load balancer (JWT is stateless).  
- Add read replicas for MySQL if needed.  
- Move Redis to a managed cluster.  
- Add caching for frequently read endpoints (courses, in Phase 2).  
- Keep auth endpoints fast by minimizing DB calls and using indexes.

Review this file and `LMS-Auth-And-Forgot-Password-Book.md` a few times; if you can explain each section in your own words, you’re ready for most backend/auth interview questions about this project.


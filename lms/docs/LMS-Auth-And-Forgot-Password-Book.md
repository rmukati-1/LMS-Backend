# LMS Backend: Authentication & Forgot Password — Complete Guide

**From app startup to scaling and interview answers**

---

## Table of Contents

1. [Big Picture: What This Backend Does](#1-big-picture-what-this-backend-does)
2. [What Happens When the App Starts](#2-what-happens-when-the-app-starts)
3. [Database, Flyway, and the User Model](#3-database-flyway-and-the-user-model)
4. [JWT, Tokens, and How They Work](#4-jwt-tokens-and-how-they-work)
5. [Refresh Token Storage and Why We Use the Database](#5-refresh-token-storage-and-why-we-use-the-database)
6. [Security Configuration and the JWT Filter](#6-security-configuration-and-the-jwt-filter)
7. [Auth Flows: Register, Login, Refresh, Logout](#7-auth-flows-register-login-refresh-logout)
8. [Forgot Password and Reset Password (Full Flow)](#8-forgot-password-and-reset-password-full-flow)
9. [Alternatives and Trade-offs](#9-alternatives-and-trade-offs)
10. [Scaling and Production Considerations](#10-scaling-and-production-considerations)
11. [Interview-Ready Explanations](#11-interview-ready-explanations)
12. [Summary for Beginners](#12-summary-for-beginners)

---

## 1. Big Picture: What This Backend Does

This backend is a Spring Boot 4 application that provides:

- **User registration** — Create an account with name, email, and password (role defaults to STUDENT).
- **Login** — Returns a short-lived access token (JWT) and a long-lived refresh token; the refresh token is stored in the database.
- **Refresh** — Exchange a valid refresh token for new access and refresh tokens (rotation).
- **Logout** — Invalidate a refresh token so it can no longer be used.
- **Forgot password** — Request an OTP by email, verify the OTP, get a reset token, then set a new password using that token.

**Tech stack:** Java 17, Spring Boot 4, Spring Security, Spring Data JPA, MySQL, Redis, Flyway, SMTP (e.g. Mailtrap), JWT (jjwt library).

---

## 2. What Happens When the App Starts

### 2.1 Spring Boot and the main class

The entry point is the class annotated with `@SpringBootApplication`. When you run the application:

- Spring Boot creates the **application context**: it scans for `@Component`, `@Service`, `@Repository`, `@RestController`, and other beans, and wires them together.
- It also applies **auto-configuration** based on the dependencies on the classpath and the properties in `application.properties`.

So at startup you get:

- A **DataSource** bean (MySQL) from `spring.datasource.*`.
- **JPA / Hibernate** from `spring.jpa.*`.
- **Flyway** from `spring.flyway.*`.
- **Redis** connection and `StringRedisTemplate` from `spring.data.redis.*`.
- **JavaMailSender** from `spring.mail.*`.
- Your custom **SecurityConfig** and **JwtFilter** are registered as part of the security filter chain.

### 2.2 Flyway runs first (before the app serves requests)

Flyway is a database migration tool. It:

- Reads SQL files from `src/main/resources/db/migration/`.
- Files are named like `V1__init.sql`, `V2__create_refresh_tokens_table.sql` (version number, double underscore, description).
- Flyway keeps a table `flyway_schema_history` in your database to record which migrations have already been applied.
- On each startup, it runs **only** migrations that have not yet been applied, in order.

So:

- **V1** creates the `users` table.
- **V2** creates the `refresh_tokens` table.

After that, your JPA entities match the database schema. You never use `hibernate.hbm2ddl.auto=update` in production; schema changes are done only through new Flyway scripts.

**Interview point:**  
"We use Flyway so that schema is versioned and reproducible in every environment. Each change is a new migration file; we don't let Hibernate auto-update the schema in production."

---

## 3. Database, Flyway, and the User Model

### 3.1 The users table (V1__init.sql)

The table has columns: `id` (primary key, auto-increment), `name`, `email` (unique), `password`, `role` (enum: STUDENT, INSTRUCTOR, ADMIN), `avatar_url`, `created_at`. All of this is created by the first Flyway migration.

### 3.2 The User entity

The `User` class is a JPA entity mapped to the `users` table. It has:

- `id`, `name`, `email`, `password`, `role` (enum), `avatarUrl`, `createdAt`.
- A `@PrePersist` method that sets `createdAt` to the current time and defaults `role` to STUDENT if null.

So the object model and the database stay in sync; JPA handles reading and writing rows.

### 3.3 UserRepository

The repository extends `JpaRepository<User, Long>`. You add methods like:

- `Optional<User> findByEmail(String email);`
- `boolean existsByEmail(String email);`

Spring Data implements these for you. They are used in registration (to check for duplicate email) and in login (to load the user by email).

---

## 4. JWT, Tokens, and How They Work

### 4.1 What is a JWT?

A JWT (JSON Web Token) is a signed string with three parts: header, payload (claims), and signature. The payload contains things like user id, email, role, and expiry. The server signs it with a secret (or private key). Later, when the client sends the token back, the server verifies the signature and reads the claims, so it knows "who" the request is without looking up the user in the database every time (for the access token).

### 4.2 JwtUtil in this project

The `JwtUtil` class uses the jjwt library and a secret from `application.properties` (`jwt.secret`). It uses the **HS256** algorithm (symmetric: same secret to sign and verify).

It provides:

- **generateAccessToken(userId, email, role)**  
  Builds a JWT with subject = userId, claims for email and role, issued-at and expiration (e.g. 15 minutes). This token is what the client sends in the `Authorization: Bearer ...` header on each request.

- **generateRefreshToken(userId)**  
  Builds a JWT with subject = userId and a custom claim `type = "refresh"`, with a long expiry (e.g. 30 days). This token is not sent on every request; it is only sent to the refresh endpoint to get a new access token (and optionally a new refresh token).

- **validateAndGetClaims(token)**  
  Verifies the signature and expiration, then returns the payload (claims). Throws if the token is invalid or expired.

- **getUserIdFromToken(token)**  
  Returns the subject (userId) from the token after validation.

- **isRefreshToken(token)**  
  Checks whether the token has the claim `type = "refresh"`. The filter uses this to reject refresh tokens when they are sent as access tokens.

So: access tokens are short-lived and stateless; refresh tokens are long-lived and are also stored in the database so they can be revoked.

### 4.3 Why two tokens?

- **Access token:** Short-lived (e.g. 15 min). If it is stolen, the damage is limited. No database lookup is needed to validate it; the server only verifies the signature and expiry.
- **Refresh token:** Long-lived (e.g. 30 days). Stored in the database so we can revoke it (logout) or rotate it (issue a new one and delete the old one). It is only used at the refresh endpoint, not on every API call.

**Alternative:** You could use asymmetric signing (e.g. RS256) so that only the auth service holds the private key and other services validate with the public key. That is useful when multiple services need to verify tokens.

---

## 5. Refresh Token Storage and Why We Use the Database

### 5.1 The refresh_tokens table

The second Flyway migration creates a table with: `id`, `user_id` (foreign key to users), `token` (the refresh token string), `expires_at`, `created_at`. There is a unique constraint on `token` so each refresh token can appear only once.

### 5.2 RefreshToken entity and repository

The entity maps to this table. The repository has methods such as:

- `findByToken(String token)` — used when the client calls the refresh endpoint.
- `deleteByToken(String token)` — used at logout and when rotating (old token is deleted).
- `deleteByUser_Id(Long userId)` — used to revoke all refresh tokens for a user (e.g. "logout everywhere").

### 5.3 RefreshTokenService

This service:

- Saves a new refresh token (with user, token string, and expiry).
- Finds a token by value and checks if it is still valid (not expired).
- Revokes by token or by user id.

So the "state" of who is allowed to refresh lives in the database. That is why we can implement logout and token rotation.

**Why not store refresh tokens in Redis?**  
You could. Storing them in the database gives you a clear audit trail and simple queries (e.g. "all sessions for this user"). Redis would be faster and could use TTL for expiry; it's a trade-off. For this project, the database is used for refresh tokens and Redis for short-lived data (OTP, reset token).

---

## 6. Security Configuration and the JWT Filter

### 6.1 SecurityConfig

In `SecurityConfig` you:

- Disable CSRF (because this is a stateless API using JWT).
- Configure which paths are public and which require authentication:
  - `/api/v1/auth/**` — permitAll (register, login, refresh, logout, forgot-password, verify-otp, reset-password).
  - Other `/api/v1/**` — require authenticated user.
- Disable default HTTP Basic and form login so the only way to be "authenticated" is via the JWT filter.
- Add the custom **JwtFilter** before the default username/password filter.

So the filter runs on every request and is responsible for turning a valid Bearer token into an authenticated user in the security context.

### 6.2 JwtFilter (OncePerRequestFilter)

The filter:

1. If the request path starts with `/api/v1/auth/`, it does nothing and calls the next filter (so login, register, etc. work without a token).
2. Otherwise it looks for the header `Authorization: Bearer <token>`.
3. If the header is missing or the token is empty, it returns 401 Unauthorized with a JSON error and does not call the rest of the chain.
4. It validates the token with `JwtUtil` (signature and expiry). If the token is a refresh token (using `isRefreshToken`), it returns 401.
5. It builds a principal (e.g. a small object with userId, email, role) and a list of authorities (e.g. ROLE_STUDENT).
6. It creates a `UsernamePasswordAuthenticationToken` with this principal and these authorities and sets it in `SecurityContextHolder.getContext().setAuthentication(...)`.
7. It calls `filterChain.doFilter(request, response)` so the request continues to the controllers.

From then on, any controller or service can get the current user from the security context. Spring Security also uses the same context for `@PreAuthorize("hasRole('INSTRUCTOR')")` and similar checks.

**Interview point:**  
"The JWT filter runs once per request. For non-auth paths it checks the Bearer token, validates it, and puts the user identity into the security context so the rest of the app can use it without parsing the token again."

---

## 7. Auth Flows: Register, Login, Refresh, Logout

### 7.1 Registration

- **Endpoint:** POST `/api/v1/auth/register`.
- **Body:** name, email, password (no role — the server sets default STUDENT).
- **Flow:**  
  Check if email already exists; if so, throw. Otherwise hash the password with BCrypt, create the user, save, and return a response with user id, name, email, role (no password).
- **Security:** The client cannot assign themselves ADMIN or INSTRUCTOR; the server controls the default role.

### 7.2 Login

- **Endpoint:** POST `/api/v1/auth/login`.
- **Body:** email, password.
- **Flow:**  
  Find user by email; if not found or password does not match (using BCrypt), throw a generic "Invalid email or password". Otherwise generate access and refresh tokens, save the refresh token in the database with expiry, and return both tokens plus user info and expiry time.
- The client stores both tokens and sends the access token in the `Authorization` header on subsequent requests.

### 7.3 Refresh

- **Endpoint:** POST `/api/v1/auth/refresh`.
- **Body:** refreshToken.
- **Flow:**  
  Ensure the token is a refresh token (via JwtUtil), validate it, look it up in the database and check it is not expired. Load the user, then **revoke the old refresh token** and issue new access and refresh tokens, saving the new refresh token. Return the new tokens.
- This is "refresh token rotation": each time you refresh, the old refresh token is invalidated. That limits the damage if a refresh token is stolen.

### 7.4 Logout

- **Endpoint:** POST `/api/v1/auth/logout`.
- **Body:** refreshToken.
- **Flow:**  
  Delete that refresh token from the database. The client should also discard the access token. The access token will still be valid until it expires (e.g. 15 minutes), but the user cannot get new tokens without logging in again.

---

## 8. Forgot Password and Reset Password (Full Flow)

### 8.1 Why this design?

We want to:

- Prove the user controls the email (via OTP).
- Then allow them to set a new password using a one-time, short-lived token (reset token).
- Not reveal whether an email is registered (same message for all emails on forgot-password).
- Avoid storing long-lived secrets; use Redis with TTL so OTP and reset token expire automatically.

### 8.2 Supporting pieces

**PasswordResetRedisService**

- Uses Redis with two key patterns:
  - `otp:reset:<email>` — value is the OTP string; TTL 10 minutes.
  - `reset:token:<token>` — value is the email; TTL 15 minutes.
- Methods: saveOtp, getOtp, deleteOtp; saveResetToken, getEmailByResetToken, deleteResetToken.
- Prefixes like `otp:reset:` and `reset:token:` keep keys organized and avoid collisions with other features.

**EmailService**

- Uses Spring's JavaMailSender (configured via `spring.mail.*` and `app.mail.from`).
- Sends an HTML email with the OTP and a note that it is valid for 10 minutes.
- Catches exceptions so that if the mail server fails, the API can still return 200 and a generic message; the error is logged.

**Mailtrap**

- In development we use Mailtrap as the SMTP server. Emails are not delivered to real mailboxes; they appear in the Mailtrap inbox on the Mailtrap website. So "mail sent but not received in Gmail" is expected when using Mailtrap.

### 8.3 Step 1: Forgot password (request OTP)

- **Endpoint:** POST `/api/v1/auth/forgot-password`.
- **Body:** email.
- **Flow:**  
  Normalize email. If the user exists, generate a 6-digit OTP (e.g. using ThreadLocalRandom), save it in Redis with key `otp:reset:<email>` and TTL 10 minutes, and send the OTP by email. Always return the same success message so we do not reveal whether the email is registered.
- **Security:** No OTP in the API response; it is only sent by email.

### 8.4 Step 2: Verify OTP

- **Endpoint:** POST `/api/v1/auth/verify-reset-otp`.
- **Body:** email, otp.
- **Flow:**  
  Get the stored OTP from Redis for that email. If it does not match or is missing (expired), return an error. If it matches, delete the OTP (one-time use), generate a random reset token (e.g. UUID), store it in Redis as `reset:token:<token>` with value = email and TTL 15 minutes, and return the resetToken to the client.
- The client then shows a "Set new password" screen and will send this token in the next step.

### 8.5 Step 3: Reset password

- **Endpoint:** POST `/api/v1/auth/reset-password`.
- **Body:** resetToken, newPassword.
- **Flow:**  
  Look up the email for this reset token in Redis. If not found (expired or invalid), return "Link expired. Please request a new one." Otherwise load the user by email, hash the new password with BCrypt, update the user, delete the reset token from Redis (one-time use), and return success.
- After that, the user can log in with the new password.

**Interview point:**  
"We use Redis for OTP and reset token so they expire automatically and we don't need a cleanup job. The flow is: prove ownership of email with OTP, then issue a short-lived reset token so the user can set a new password once."

---

## 9. Alternatives and Trade-offs

### 9.1 Where to store OTP and reset token

- **Current: Redis with TTL**  
  Pros: Automatic expiry, fast, no extra table. Cons: No long-term audit trail; requires Redis.

- **Alternative: Database table**  
  Pros: Audit trail, no Redis dependency. Cons: Need a job to delete expired rows; more DB load.

You could also store only in DB and use a scheduled task to delete expired rows.

### 9.2 Email: OTP in email vs. reset link in email

- **Current:** Email contains the OTP; the reset token is returned by the API and used in a second request. Good for mobile apps where the user types the OTP.
- **Alternative:** Email contains a link with the reset token in the URL (e.g. `https://yourapp.com/reset?token=...`). User clicks and is taken to a page to set a new password. Common for web apps.

Both can be secure; the choice depends on whether the primary client is web or mobile.

### 9.3 Revoking access tokens

- **Current:** Access tokens are stateless and valid until expiry (e.g. 15 min). We do not store them. Revoking a refresh token at logout does not revoke the current access token immediately.
- **Alternative:** Store access token identifiers (e.g. jti) in Redis and check on each request. Then you can blacklist a token and revoke it immediately. Trade-off: every request hits Redis and the system is no longer fully stateless.

For many applications, short-lived access tokens plus revocable refresh tokens are enough.

### 9.4 JWT: HS256 vs. RS256

- **HS256 (current):** One secret; same key signs and verifies. Simple; good for a single service.
- **RS256:** Private key signs, public key verifies. Other services can verify tokens without holding the secret. Better when you have multiple services or want to separate the issuer from the verifiers.

---

## 10. Scaling and Production Considerations

### 10.1 Horizontal scaling

Because access tokens are stateless, any instance of your application can validate them as long as they share the same `jwt.secret`. You can run multiple instances behind a load balancer without sticky sessions. The only stateful parts are: database (users, refresh tokens) and Redis (OTP, reset tokens).

### 10.2 Database

- Add indexes on frequently queried columns (e.g. `users.email`, `refresh_tokens.token` — you likely already have unique constraints that act as indexes).
- For very high read load, you could add read replicas and route read-only queries (e.g. "find user by email" for login) to replicas; write operations (registration, saving refresh tokens, updating password) go to the primary.

### 10.3 Redis

- Used for OTP and reset tokens; the number of operations is usually modest. Redis is very fast; if needed, you can scale with Redis Cluster or a managed Redis service.
- Keep Redis in the same region as the app to minimize latency.

### 10.4 Email

- Sending email can be slow. For high volume, you can push "send OTP email" to a queue (e.g. RabbitMQ, Kafka) and have a worker send it asynchronously, so the forgot-password API returns quickly. For moderate traffic, sending synchronously is acceptable.

### 10.5 Secrets and configuration

- Do not commit real passwords or API keys. Use environment variables or a secrets manager for `jwt.secret`, database password, Redis password (if any), and SMTP credentials. In production, use a real SMTP provider (SendGrid, SES, etc.) and real Redis/DB with proper credentials.

---

## 11. Interview-Ready Explanations

### How does your JWT authentication work?

We use two tokens. On login we validate the user with BCrypt, then issue an access token (JWT, 15 min) with userId, email, and role, and a refresh token (JWT, 30 days) with userId and a type claim. The refresh token is also stored in the database. The client sends the access token in the Authorization header on each request. A filter validates the token and sets the user in the security context. When the access token expires, the client calls the refresh endpoint with the refresh token; we validate it, check it in the DB, rotate it (revoke old, issue new), and return new tokens. So access is stateless and fast; refresh tokens are stateful so we can revoke them on logout.

### How does the forgot-password flow work?

User enters email; we check if it exists. If it does, we generate a 6-digit OTP, store it in Redis with a 10-minute TTL, and send it by email. We always return the same message to avoid email enumeration. User enters the OTP; we verify it against Redis, then delete the OTP and issue a reset token (random UUID), store it in Redis with a 15-minute TTL, and return it. User submits the reset token and new password; we look up the email from Redis, update the user's password with BCrypt, and delete the token. Redis TTL ensures OTP and reset token expire automatically.

### Why Redis for OTP instead of the database?

OTPs and reset tokens are short-lived and high in volume over time. With Redis we get a TTL so they disappear automatically; we don't need a cleanup job or a growing table. If we needed an audit log of reset attempts, we could additionally write to a database table.

### How do you prevent enumeration and brute force on forgot password?

We never tell the client whether the email exists; we always return the same message. The OTP is one-time (deleted after successful verify) and has a short TTL. We could add rate limiting per IP or per email to limit how many OTP requests someone can make.

---

## 12. Summary for Beginners

- **Passwords** are never stored in plain text; we store only BCrypt hashes.
- **Access token** is a short-lived JWT that proves identity on each request; we don't store it on the server.
- **Refresh token** is a long-lived JWT that we also store in the database so we can revoke it (logout) or rotate it (issue a new one and delete the old one).
- **Forgot password** has three steps: request OTP (sent only by email), verify OTP and get a reset token, then set a new password with that token. OTP and reset token live in Redis and expire automatically.
- **Mailtrap** in development catches all outgoing email; nothing is delivered to real inboxes until you switch to a real SMTP provider.

If you understand these points, you can walk through the code and explain each part to someone else or in an interview.

---

*End of document. You can convert this Markdown file to PDF using a tool such as Pandoc, VS Code's "Markdown PDF" extension, or by pasting into Google Docs / Word and exporting as PDF.*

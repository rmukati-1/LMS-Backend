## EduTrack AI – Backend (Spring Boot)

### Overview

This is the backend for the EduTrack AI LMS. It provides:

- User registration and login
- JWT-based authentication (access + refresh tokens)
- Forgot-password flow with OTP and reset token
- Rate-limited OTP sending using Redis
- Consistent JSON error responses for all failures

Tech stack:

- Java 17
- Spring Boot 4.x
- MySQL (users, refresh tokens)
- Redis (OTP, reset token, rate limit counters)
- Flyway (DB migrations)
- Spring Security + JWT (jjwt)
- Spring Mail (Mailtrap for dev)

---

### 1. Prerequisites

- **Java 17+** installed (`java -version`)
- **Maven** installed (`mvn -v`) – or use your IDE’s built-in Maven support
- **MySQL** running locally (e.g. `localhost:3306`)
- **Redis** running locally (e.g. `redis-server`, default port 6379)
- A **Mailtrap** (or SMTP) account for dev emails

---

### 2. Project structure

- `lms/pom.xml` – Maven config and dependencies
- `lms/src/main/java/com/rishabh/lms/LmsBackendApplication.java` – app entry point
- `lms/src/main/resources/application.properties` – environment config
- `lms/src/main/resources/db/migration/` – Flyway migrations
  - `V1__init.sql` – users table
  - `V2__create_refresh_tokens_table.sql` – refresh_tokens table
- `lms/src/main/java/com/rishabh/lms/auth` – auth, JWT, forgot-password
- `lms/src/main/java/com/rishabh/lms/common` – error codes, exceptions, global exception handler

---

### 3. Configure the environment

Edit `lms/src/main/resources/application.properties` as needed:

```properties
# Server
server.port=8080

# MySQL
spring.datasource.url=jdbc:mysql://localhost:3306/lms?useSSL=false&serverTimezone=UTC
spring.datasource.username=your_mysql_user
spring.datasource.password=your_mysql_password

spring.jpa.hibernate.ddl-auto=none
spring.jpa.show-sql=true

# Flyway
spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration

# Redis
spring.data.redis.host=localhost
spring.data.redis.port=6379

# JWT
jwt.secret=change_me_to_a_long_random_string
jwt.access-token-expiration-minutes=15
jwt.refresh-token-expiration-days=30

# Mail (dev via Mailtrap)
spring.mail.host=smtp.mailtrap.io
spring.mail.port=2525
spring.mail.username=YOUR_MAILTRAP_USERNAME
spring.mail.password=YOUR_MAILTRAP_PASSWORD
spring.mail.properties.mail.smtp.auth=true
spring.mail.properties.mail.smtp.starttls.enable=true
app.mail.from=no-reply@edutrack.ai
```

> Use real secrets only in local env variables / a separate config file, not in Git.

---

### 4. Database migrations

On app startup, Flyway will:

- Create `users` table from `V1__init.sql`
- Create `refresh_tokens` table from `V2__create_refresh_tokens_table.sql`

No extra command is needed; just ensure the MySQL database `lms` exists:

```sql
CREATE DATABASE lms CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

---

### 5. Running Redis

Local:

```bash
redis-server
```

Verify:

```bash
redis-cli PING
# PONG
```

---

### 6. Build and run the backend

From the `LMS-Backend/lms` directory:

```bash
mvn clean install
mvn spring-boot:run
```

Or run `LmsBackendApplication` from your IDE.

The API will be available at:

- `http://localhost:8080`

---

### 7. Key endpoints (auth + forgot password)

Base path: `/api/v1/auth`

- `POST /register` – register new user
- `POST /login` – login, returns `accessToken`, `refreshToken`
- `POST /refresh` – refresh access token using refresh token
- `POST /logout` – revoke refresh token
- `POST /forgot-password` – start forgot-password (send OTP)
- `POST /verify-reset-otp` – verify OTP, returns `resetToken`
- `POST /reset-password` – reset password using `resetToken`

---

### 8. Error handling and codes

All errors return JSON like:

```json
{
  "message": "Human-readable message",
  "code": "SOME_ERROR_CODE",
  "status": 401,
  "timestamp": "2026-03-06T12:00:00"
}
```

Examples:

- `INVALID_CREDENTIALS` (401) – bad email/password
- `OTP_EXPIRED` (410) – OTP expired
- `OTP_INVALID` (401) – wrong OTP
- `OTP_RATE_LIMITED` (429) – more than 5 OTP requests in 15 minutes
- `RESET_TOKEN_EXPIRED` (410) – reset link/token expired
- `REFRESH_TOKEN_EXPIRED` / `REFRESH_TOKEN_INVALID` (401/410) – session expired/invalid
- `INTERNAL_ERROR` (500) – unhandled server error

These codes are used by the iOS app to show the correct banners.

---

### 9. OTP rate limiting

Forgot-password OTP requests are limited with Redis:

- Key: `otp:rate:<email>`
- Max: 5 requests per 15 minutes
- Exceeding the limit throws `RateLimitException` → 429 + `OTP_RATE_LIMITED`

---

### 10. JWT behavior

- Access token:
  - Lifetime: 15 minutes
  - Sent in `Authorization: Bearer <token>`
- Refresh token:
  - Stored in DB (`refresh_tokens`)
  - Used only on `/refresh`
- `JwtFilter`:
  - Skips `/api/v1/auth/**`
  - Validates access token for `/api/v1/**` and sets authenticated user in `SecurityContext`
  - On invalid/expired tokens, returns JSON `ErrorResponse` from the filter itself.
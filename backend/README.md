# JobFit Backend — Spring Boot 3.3 REST API

## Overview

RESTful backend for **JobFit — Employment Agency Web Application** built with Java 21, Spring Boot `3.3.5`, Spring Security 6 (Stateless JWT + Revocable Refresh Tokens), Spring Data JPA (MySQL 8.0+ InnoDB), Bucket4j rate limiting, Jsoup input sanitization, and SpringDoc OpenAPI 3.

## Package Structure

```text
src/main/java/com/jobfit/
├── common/        # [Huy] ApiResponse, PageResponse, BaseAuditEntity, GlobalExceptionHandler, HtmlSanitizer
├── config/        # [Huy] SecurityConfig, CorsConfig, OpenApiConfig, RateLimitFilter, JpaAuditingConfig
├── auth/          # [Huy] AuthController, UserController, JwtService, User, RefreshToken
├── admin/         # [Huy] AdminUserController, AuditLogService, AdminAuditLogController
├── company/       # [Khoa] Company CRUD, ownership & soft-delete validation
├── skill/         # [Khoa] Skill CRUD & in-use guards
├── job/           # [Khoa] Job CRUD, FULLTEXT search, moderation, matching, recommendations, scheduler
├── resume/        # [Thịnh] Resume CRUD, secure PDF upload & Apache PDFBox auto-parser
├── application/   # [Thịnh] Application CRUD & 8-state workflow state machine
├── interview/     # [Thịnh] Interview scheduling, conflict detection, .ics export & reminder scheduler
└── notification/  # [Thịnh] Real-time SSE notifications & async SMTP emails
```

## Local Setup & Commands

1. Ensure MySQL 8.0+ is running and initialized with `../database/schema.sql` and `../database/seed-data.sql`.
2. Export environment variables from `../.env.example` (specifically `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`).
3. Run locally with the `dev` profile:
   ```bash
   mvn spring-boot:run -Dspring-boot.run.profiles=dev
   ```
4. Run unit and integration tests:
   ```bash
   mvn clean test
   ```
5. Build production JAR:
   ```bash
   mvn clean package -DskipTests
   ```

## Swagger / OpenAPI Documentation

Once running, inspect all endpoints at:
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

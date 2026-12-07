# JobFit REST API Documentation (`/api/v1`)

Interactive OpenAPI 3 / Swagger UI is available at `/swagger-ui.html` (OpenAPI JSON at `/v3/api-docs`) when the Spring Boot backend is running.

---

## 1. Conventions

- **Base URL:** `/api/v1`
- **Content-Type:** `application/json; charset=UTF-8`
- **Authentication:** Stateless JWT Bearer token in header `Authorization: Bearer <accessToken>` (15-minute TTL). Refresh tokens (7-day TTL) are stored hashed in MySQL `refresh_tokens` and revocable on logout or password change.
- **RBAC Roles:** `ADMIN`, `STAFF`, `EMPLOYER`, `JOB_SEEKER`.
- **Rate Limiting:** `POST /api/v1/auth/login` is protected by Bucket4j (5 failed attempts / minute / client IP -> `429 Too Many Requests` with `Retry-After` header).

---

## 2. Standard Response Envelopes

### Success Response (`ApiResponse<T>`)

```json
{
  "success": true,
  "message": "Operation completed successfully",
  "data": {},
  "timestamp": "2026-12-07T08:30:00Z"
}
```

### Paginated Response (`PageResponse<T>`)

Configurable page sizes: `10`, `20`, `50`, `100`.

```json
{
  "success": true,
  "message": "Fetched successfully",
  "data": {
    "items": [],
    "page": 0,
    "size": 20,
    "totalElements": 50,
    "totalPages": 3,
    "from": 1,
    "to": 20
  },
  "timestamp": "2026-12-07T08:30:00Z"
}
```

### Error Response

```json
{
  "success": false,
  "errorCode": "VALIDATION_ERROR",
  "message": "Request validation failed",
  "fieldErrors": {
    "email": "Must be a valid email address"
  },
  "timestamp": "2026-12-07T08:30:00Z"
}
```

---

## 3. Standard HTTP Status Codes

| Code | Error Code | Usage |
| :--- | :--- | :--- |
| `200 OK` | — | Successful `GET`, `PUT`, `PATCH`, or `DELETE` |
| `201 Created` | — | Resource successfully created (`POST`) |
| `400 Bad Request` | `VALIDATION_ERROR`, `BAD_REQUEST` | Bean validation failure, malformed JSON, invalid filter parameter |
| `401 Unauthorized` | `UNAUTHORIZED`, `INVALID_CREDENTIALS`, `TOKEN_EXPIRED` | Missing, expired, or invalid JWT / credentials |
| `403 Forbidden` | `FORBIDDEN` | Insufficient RBAC role or IDOR resource ownership violation |
| `404 Not Found` | `RESOURCE_NOT_FOUND` | Requested entity does not exist or is soft-deleted |
| `409 Conflict` | `CONFLICT`, `DUPLICATE_EMAIL`, `BUSINESS_RULE_VIOLATION` | Duplicate unique key, self-demotion, last-admin guard, workflow/interview conflict |
| `429 Too Many Requests` | `RATE_LIMIT_EXCEEDED` | Login brute-force rate limit exceeded (includes `Retry-After` header) |
| `500 Internal Server Error` | `INTERNAL_SERVER_ERROR` | Unexpected server error (sanitized in `prod` profile) |

---

## 4. Planned & Implemented Endpoint Index

### Authentication & Profile (`auth/` — Phạm Gia Huy)

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Public | Register a `JOB_SEEKER` or `EMPLOYER` account |
| `POST` | `/api/v1/auth/login` | Public (Rate-Limited) | Authenticate with email/password and issue access + refresh tokens |
| `POST` | `/api/v1/auth/refresh` | Public | Exchange a valid refresh token for a new token pair |
| `POST` | `/api/v1/auth/logout` | Authenticated | Revoke the provided refresh token |
| `GET` | `/api/v1/auth/verify-email?token=...` | Public | Verify account email using the issued verification token |
| `GET` | `/api/v1/users/me` | Authenticated | Retrieve current authenticated user profile |
| `PUT` | `/api/v1/users/me` | Authenticated | Update current user's profile (`fullName`, `phone`) |
| `PUT` | `/api/v1/users/me/password` | Authenticated | Change password (verifies old password, revokes active refresh tokens) |

### Admin Users & Audit Trail (`admin/` — Phạm Gia Huy)

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/admin/users` | `ADMIN` | Multi-criteria search, 5+ filters, multi-column sort, pagination (`10/20/50/100`) |
| `GET` | `/api/v1/admin/users/{id}` | `ADMIN` | Retrieve user details by ID |
| `POST` | `/api/v1/admin/users` | `ADMIN` | Create user account with any role |
| `PUT` | `/api/v1/admin/users/{id}` | `ADMIN` | Update user profile, role, and verification/active status |
| `PATCH` | `/api/v1/admin/users/{id}/role` | `ADMIN` | Change user role (blocks self-demotion and removing last active `ADMIN`) |
| `PATCH` | `/api/v1/admin/users/{id}/status` | `ADMIN` | Soft deactivate/reactivate user (blocks self-deactivation and last active `ADMIN`) |
| `GET` | `/api/v1/admin/audit-logs` | `ADMIN` | Filterable, sortable, paginated audit trail (`entityName`, `action`, `actorId`, date range) |

> *Full JSON request/response payloads and cURL examples for `auth/` and `admin/` endpoints are finalized alongside the service implementations.*

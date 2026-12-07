# JobFit REST API Documentation (`/api/v1`)

Interactive OpenAPI 3 / Swagger UI is available at `/swagger-ui.html` (OpenAPI JSON at `/v3/api-docs`) when the Spring Boot backend is running.

---

## 1. Conventions

- **Base URL:** `/api/v1`
- **Content-Type:** `application/json; charset=UTF-8`
- **Authentication:** Stateless JWT Bearer token in header `Authorization: Bearer <accessToken>` (15-minute TTL, HS256). Refresh tokens (7-day TTL) are opaque 256-bit tokens stored as SHA-256 hashes in MySQL `refresh_tokens`, rotated on `/refresh`, and revoked on logout, password change, role change, or account deactivation.
- **RBAC Roles:** `ADMIN`, `STAFF`, `EMPLOYER`, `JOB_SEEKER`.
- **Rate Limiting:** `POST /api/v1/auth/login` is protected by Bucket4j (5 failed attempts / minute / client IP -> `429 Too Many Requests` with `Retry-After` header).
- **Security Headers:** Every response carries `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy: strict-origin-when-cross-origin`.

---

## 2. Standard Response Envelopes

### Success Response (`ApiResponse<T>`)

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "timestamp": "2026-12-07T08:30:00Z"
}
```

### Paginated Response (`PageResponse<T>`)

Configurable page sizes strictly validated to `10`, `20`, `50`, or `100` (other values return `400 INVALID_PAGE_SIZE`).

```json
{
  "success": true,
  "message": "Users retrieved successfully.",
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

### Error Response (`ApiResponse<Void>`)

```json
{
  "success": false,
  "errorCode": "VALIDATION_ERROR",
  "message": "Validation failed. Please check the highlighted fields.",
  "fieldErrors": {
    "email": "Email must be a valid email address"
  },
  "timestamp": "2026-12-07T08:30:00Z"
}
```

---

## 3. Standard HTTP Status Codes & Error Codes

| HTTP Status | `errorCode` | Usage |
| :--- | :--- | :--- |
| `200 OK` | — | Successful `GET`, `PUT`, `PATCH`, or `POST` action |
| `201 Created` | — | Resource successfully created (`POST /auth/register`, `POST /admin/users`) |
| `400 Bad Request` | `VALIDATION_ERROR`, `BAD_REQUEST`, `INVALID_REGISTRATION_ROLE`, `INVALID_PAGE`, `INVALID_PAGE_SIZE`, `INVALID_SORT_FIELD`, `INVALID_SORT_DIRECTION`, `INVALID_DATE_RANGE`, `INVALID_VERIFICATION_TOKEN`, `EXPIRED_VERIFICATION_TOKEN`, `SAME_PASSWORD` | Bean validation failures (`fieldErrors`), malformed JSON, invalid filter/pagination/sort parameters |
| `401 Unauthorized` | `UNAUTHORIZED`, `INVALID_CREDENTIALS`, `INVALID_CURRENT_PASSWORD`, `INVALID_REFRESH_TOKEN`, `TOKEN_EXPIRED` | Missing, invalid, revoked, or expired JWT / refresh token / password |
| `403 Forbidden` | `FORBIDDEN` | Insufficient RBAC role, deactivated account, or IDOR resource ownership violation |
| `404 Not Found` | `RESOURCE_NOT_FOUND` | Requested user or endpoint does not exist |
| `409 Conflict` | `DUPLICATE_EMAIL`, `SELF_DEACTIVATION_FORBIDDEN`, `SELF_ROLE_CHANGE_FORBIDDEN`, `LAST_ACTIVE_ADMIN_REQUIRED`, `DATA_INTEGRITY_CONFLICT` | Duplicate email, admin self-lockout/self-demotion, last active admin protection, or uniqueness conflict |
| `429 Too Many Requests` | `RATE_LIMIT_EXCEEDED` | Login brute-force rate limit exceeded (includes `Retry-After` response header in seconds) |
| `500 Internal Server Error` | `INTERNAL_SERVER_ERROR` | Unexpected server error (sanitized message when `app.debug-errors=false` in `prod`) |

---

## 4. Endpoint Index (`auth/` and `admin/` — Phạm Gia Huy)

### Authentication & Profile (`auth/`)

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Public | Register a `JOB_SEEKER` or `EMPLOYER` account |
| `POST` | `/api/v1/auth/login` | Public (Rate-Limited) | Authenticate with email/password and issue access + refresh tokens |
| `POST` | `/api/v1/auth/refresh` | Public | Rotate a valid refresh token for a fresh JWT pair |
| `POST` | `/api/v1/auth/logout` | Authenticated | Revoke a specific refresh token or all active tokens for the user |
| `GET` | `/api/v1/auth/verify-email?token=...` | Public | Verify email address using one-time token |
| `GET` | `/api/v1/users/me` | Authenticated | Retrieve current authenticated user profile |
| `PUT` | `/api/v1/users/me` | Authenticated | Update current user's profile (`fullName`, `phone`) |
| `PUT` | `/api/v1/users/me/password` | Authenticated | Change password (verifies current password, revokes all active refresh tokens) |

### Admin Users & Audit Trail (`admin/`)

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/admin/users` | `ADMIN` | Multi-criteria search, 6 filters, multi-column sort, pagination (`10/20/50/100`) |
| `GET` | `/api/v1/admin/users/summary` | `ADMIN` | Numeric KPI counters grouped by role, active state, and email verification |
| `GET` | `/api/v1/admin/users/{id}` | `ADMIN` | Retrieve user details by ID |
| `POST` | `/api/v1/admin/users` | `ADMIN` | Create user account with any RBAC role |
| `PUT` | `/api/v1/admin/users/{id}` | `ADMIN` | Update user profile, role, active state, and verification status |
| `PATCH` | `/api/v1/admin/users/{id}/role` | `ADMIN` | Change user role (blocks self-demotion & last active `ADMIN`, revokes refresh tokens) |
| `PATCH` | `/api/v1/admin/users/{id}/status` | `ADMIN` | Soft deactivate/reactivate user (blocks self-deactivation & last active `ADMIN`, revokes refresh tokens) |
| `GET` | `/api/v1/admin/audit-logs` | `ADMIN` | Filterable, sortable, paginated immutable audit trail with parsed JSON snapshots |

---

## 5. Detailed Reference — Authentication & Profile (`auth/`)

### 5.1 `POST /api/v1/auth/register`

Registers a new `JOB_SEEKER` (default if `role` is omitted) or `EMPLOYER` account. Attempts to register as `ADMIN` or `STAFF` return `400 INVALID_REGISTRATION_ROLE`.

**Request Body:**

```json
{
  "email": "candidate.new@jobfit.vn",
  "password": "StrongPass123!",
  "fullName": "Nguyen Minh Anh",
  "phone": "+84901234567",
  "role": "JOB_SEEKER"
}
```

**Success Response (`201 Created`):**

```json
{
  "success": true,
  "message": "Account registered successfully.",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
    "refreshToken": "opaque-base64url-token...",
    "tokenType": "Bearer",
    "expiresIn": 900,
    "verificationRequired": true,
    "user": {
      "id": 51,
      "email": "candidate.new@jobfit.vn",
      "fullName": "Nguyen Minh Anh",
      "phone": "+84901234567",
      "role": "JOB_SEEKER",
      "active": true,
      "emailVerified": false,
      "createdAt": "2026-12-07T10:15:00",
      "updatedAt": "2026-12-07T10:15:00"
    }
  },
  "timestamp": "2026-12-07T10:15:00Z"
}
```

**Error Cases:** `400 VALIDATION_ERROR`, `400 INVALID_REGISTRATION_ROLE`, `409 DUPLICATE_EMAIL`.

---

### 5.2 `POST /api/v1/auth/login`

Authenticates with BCrypt(10) password verification. Rate-limited to **5 failed attempts per minute per IP**.

**Request Body:**

```json
{
  "email": "admin@jobfit.vn",
  "password": "Admin123!"
}
```

**Success Response (`200 OK`):** Same `AuthResponse` structure as `/register`.

**Rate Limit Response (`429 Too Many Requests`, header `Retry-After: 60`):**

```json
{
  "success": false,
  "errorCode": "RATE_LIMIT_EXCEEDED",
  "message": "Too many failed login attempts. Please try again in 60 seconds.",
  "timestamp": "2026-12-07T10:20:00Z"
}
```

**Other Error Cases:** `400 VALIDATION_ERROR`, `401 INVALID_CREDENTIALS`, `403 FORBIDDEN` (deactivated account).

---

### 5.3 `POST /api/v1/auth/refresh`

Rotates a valid refresh token (revokes the old token row and issues a new Access + Refresh pair).

**Request Body:**

```json
{
  "refreshToken": "opaque-base64url-token..."
}
```

**Success Response (`200 OK`):** Fresh `AuthResponse` payload.
**Error Cases:** `400 VALIDATION_ERROR`, `401 INVALID_REFRESH_TOKEN`, `401 TOKEN_EXPIRED`, `403 FORBIDDEN`.

---

### 5.4 `POST /api/v1/auth/logout`

Requires `Authorization: Bearer <accessToken>`. Revokes the submitted `refreshToken` if provided, or revokes all active refresh tokens owned by the authenticated user if the body is empty.

**Request Body (optional):**

```json
{
  "refreshToken": "opaque-base64url-token..."
}
```

**Success Response (`200 OK`):**

```json
{
  "success": true,
  "message": "Logged out successfully.",
  "timestamp": "2026-12-07T10:25:00Z"
}
```

---

### 5.5 `GET /api/v1/auth/verify-email?token=<rawToken>`

Marks `email_verified = 1`, clears the one-time token, and records a `VERIFY_EMAIL` audit log entry.

**Success Response (`200 OK`):**

```json
{
  "success": true,
  "message": "Email verified successfully.",
  "timestamp": "2026-12-07T10:26:00Z"
}
```

**Error Cases:** `400 INVALID_VERIFICATION_TOKEN`, `400 EXPIRED_VERIFICATION_TOKEN`.

---

### 5.6 `GET /api/v1/users/me` & `PUT /api/v1/users/me`

Requires `Authorization: Bearer <accessToken>`. `PUT` sanitizes `fullName` and `phone` via Jsoup and records an `UPDATE_PROFILE` audit entry.

**`PUT /api/v1/users/me` Request Body:**

```json
{
  "fullName": "Le Quoc Bao",
  "phone": "+84908887766"
}
```

**Success Response (`200 OK`):**

```json
{
  "success": true,
  "message": "Profile updated successfully.",
  "data": {
    "id": 4,
    "email": "seeker@jobfit.vn",
    "fullName": "Le Quoc Bao",
    "phone": "+84908887766",
    "role": "JOB_SEEKER",
    "active": true,
    "emailVerified": true,
    "createdAt": "2026-11-01T08:00:00",
    "updatedAt": "2026-12-07T10:30:00"
  },
  "timestamp": "2026-12-07T10:30:00Z"
}
```

---

### 5.7 `PUT /api/v1/users/me/password`

Verifies `currentPassword`, hashes `newPassword` with BCrypt(10), revokes all active refresh tokens for the user, and records a `PASSWORD_CHANGE` audit entry (never logging credentials).

**Request Body:**

```json
{
  "currentPassword": "Seeker123!",
  "newPassword": "NewStrongPass456!"
}
```

**Success Response (`200 OK`):**

```json
{
  "success": true,
  "message": "Password changed successfully. Please sign in again on other devices.",
  "timestamp": "2026-12-07T10:32:00Z"
}
```

**Error Cases:** `400 VALIDATION_ERROR`, `400 SAME_PASSWORD`, `401 INVALID_CURRENT_PASSWORD`.

---

## 6. Detailed Reference — Admin Users & Audit Trail (`admin/`)

All `/api/v1/admin/**` endpoints require an authenticated `ADMIN` JWT (`401 UNAUTHORIZED` if missing, `403 FORBIDDEN` for `STAFF`/`EMPLOYER`/`JOB_SEEKER`).

### 6.1 `GET /api/v1/admin/users`

Multi-criteria search across `email`, `fullName`, and `phone` plus 6 filter parameters, multi-column sorting, and configurable pagination.

**Query Parameters:**

| Parameter | Type | Default | Description |
| :--- | :--- | :--- | :--- |
| `keyword` | `string` | — | Case-insensitive partial match across `email`, `fullName`, `phone` (LIKE wildcards escaped) |
| `role` | `enum` | — | Filter by `ADMIN`, `STAFF`, `EMPLOYER`, or `JOB_SEEKER` |
| `isActive` | `boolean` | — | Filter by active (`true`) or soft-deactivated (`false`) status |
| `emailVerified` | `boolean` | — | Filter by email verification status (`true` / `false`) |
| `createdFrom` | `YYYY-MM-DD` | — | Inclusive lower bound on `createdAt` |
| `createdTo` | `YYYY-MM-DD` | — | Inclusive upper bound on `createdAt` |
| `hasPhone` | `boolean` | — | Filter users with (`true`) or without (`false`) a phone number |
| `page` | `int` | `0` | Zero-based page index (`>= 0`) |
| `size` | `int` | `20` | Page size: strictly `10`, `20`, `50`, or `100` |
| `sort` | `string[]` | `createdAt,desc` | Repeatable `field,direction` pairs; allowed fields: `id`, `email`, `fullName`, `role`, `active`, `emailVerified`, `createdAt`, `updatedAt` |

**Example Request:**

```text
GET /api/v1/admin/users?keyword=techviet&role=EMPLOYER&isActive=true&size=10&sort=role,asc&sort=createdAt,desc
```

**Success Response (`200 OK`):**

```json
{
  "success": true,
  "message": "Users retrieved successfully.",
  "data": {
    "items": [
      {
        "id": 3,
        "email": "hr@techviet.vn",
        "fullName": "Tran Hoang Nam",
        "phone": "+84903334455",
        "role": "EMPLOYER",
        "active": true,
        "emailVerified": true,
        "createdAt": "2026-11-01T08:00:00",
        "updatedAt": "2026-12-07T09:00:00",
        "createdBy": 1,
        "updatedBy": 1
      }
    ],
    "page": 0,
    "size": 10,
    "totalElements": 1,
    "totalPages": 1,
    "from": 1,
    "to": 1
  },
  "timestamp": "2026-12-07T10:40:00Z"
}
```

---

### 6.2 `GET /api/v1/admin/users/summary`

Returns numeric KPI counters for the Admin Users summary cards.

**Success Response (`200 OK`):**

```json
{
  "success": true,
  "message": "User summary retrieved successfully.",
  "data": {
    "totalUsers": 50,
    "activeUsers": 48,
    "inactiveUsers": 2,
    "verifiedUsers": 46,
    "adminCount": 2,
    "staffCount": 4,
    "employerCount": 14,
    "jobSeekerCount": 30
  },
  "timestamp": "2026-12-07T10:41:00Z"
}
```

---

### 6.3 `GET /api/v1/admin/users/{id}`

Retrieves a single user's administrative details (`200 OK` or `404 RESOURCE_NOT_FOUND`).

---

### 6.4 `POST /api/v1/admin/users`

Creates a new account with any RBAC role (`ADMIN`, `STAFF`, `EMPLOYER`, `JOB_SEEKER`). Records a `CREATE` audit log entry.

**Request Body:**

```json
{
  "email": "moderator@jobfit.vn",
  "password": "StaffPass123!",
  "fullName": "Vo Thanh Tung",
  "phone": "+84912345678",
  "role": "STAFF",
  "active": true,
  "emailVerified": true
}
```

**Success Response (`201 Created`):** `ApiResponse<AdminUserResponse>`.
**Error Cases:** `400 VALIDATION_ERROR`, `409 DUPLICATE_EMAIL`.

---

### 6.5 `PUT /api/v1/admin/users/{id}`

Updates profile, role, active state, and email verification status. Revokes active refresh tokens if deactivated or if the role changes. Records an `UPDATE` audit log with `oldData` and `newData` snapshots.

**Request Body:**

```json
{
  "fullName": "Vo Thanh Tung",
  "phone": "+84912345678",
  "role": "STAFF",
  "active": true,
  "emailVerified": true
}
```

**Success Response (`200 OK`):** `ApiResponse<AdminUserResponse>`.
**Error Cases:** `400 VALIDATION_ERROR`, `404 RESOURCE_NOT_FOUND`, `409 SELF_DEACTIVATION_FORBIDDEN`, `409 SELF_ROLE_CHANGE_FORBIDDEN`, `409 LAST_ACTIVE_ADMIN_REQUIRED`.

---

### 6.6 `PATCH /api/v1/admin/users/{id}/role`

Changes a user's RBAC role, revokes their active refresh tokens, and records a `ROLE_CHANGE` audit entry.

**Request Body:**

```json
{
  "role": "STAFF"
}
```

**Conflict Example (`409 Conflict` when an Admin tries to demote themselves):**

```json
{
  "success": false,
  "errorCode": "SELF_ROLE_CHANGE_FORBIDDEN",
  "message": "Administrators cannot demote their own ADMIN role.",
  "timestamp": "2026-12-07T10:45:00Z"
}
```

---

### 6.7 `PATCH /api/v1/admin/users/{id}/status`

Soft-deactivates (`active: false`) or reactivates (`active: true`) a user account. On deactivation, revokes all active refresh tokens immediately and records a `STATUS_CHANGE` audit entry.

**Request Body:**

```json
{
  "active": false
}
```

**Conflict Example (`409 Conflict` when attempting to deactivate the last active ADMIN):**

```json
{
  "success": false,
  "errorCode": "LAST_ACTIVE_ADMIN_REQUIRED",
  "message": "Cannot demote or deactivate the last active ADMIN account.",
  "timestamp": "2026-12-07T10:46:00Z"
}
```

---

### 6.8 `GET /api/v1/admin/audit-logs`

Returns filterable, multi-column sortable, paginated immutable audit trail records with batch-loaded actor identity (N+1-free) and parsed JSON `oldData` / `newData` snapshots.

**Query Parameters:**

| Parameter | Type | Default | Description |
| :--- | :--- | :--- | :--- |
| `entityName` | `string` | — | Case-insensitive exact match (e.g., `USER`, `COMPANY`, `JOB`, `APPLICATION`, `INTERVIEW`) |
| `action` | `string` | — | Case-insensitive exact match (e.g., `REGISTER`, `LOGIN`, `CREATE`, `UPDATE`, `ROLE_CHANGE`, `STATUS_CHANGE`, `PASSWORD_CHANGE`) |
| `actorId` | `long` | — | Filter by acting user ID |
| `fromDate` | `YYYY-MM-DD` | — | Inclusive start date |
| `toDate` | `YYYY-MM-DD` | — | Inclusive end date |
| `page` | `int` | `0` | Zero-based page index |
| `size` | `int` | `20` | Strictly `10`, `20`, `50`, or `100` |
| `sort` | `string[]` | `createdAt,desc` | Allowed fields: `id`, `createdAt`, `entityName`, `entityId`, `action`, `actorId` |

**Success Response (`200 OK`):**

```json
{
  "success": true,
  "message": "Audit logs retrieved successfully.",
  "data": {
    "items": [
      {
        "id": 77,
        "actorId": 1,
        "actorEmail": "admin@jobfit.vn",
        "actorFullName": "Pham Gia Huy",
        "entityName": "USER",
        "entityId": 3,
        "action": "STATUS_CHANGE",
        "oldData": {
          "active": true
        },
        "newData": {
          "active": false
        },
        "ipAddress": "127.0.0.1",
        "createdAt": "2026-12-07T10:46:00"
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1,
    "from": 1,
    "to": 1
  },
  "timestamp": "2026-12-07T10:47:00Z"
}
```

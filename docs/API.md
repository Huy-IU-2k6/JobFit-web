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

---

## 7. Candidate Pipeline Endpoints (`resume/`, `application/`, `interview/`, `notification/` — Lê Tấn Thịnh)

### 7.1 Endpoint Index

#### Resumes (`resume/`)

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/resumes` (multipart) | `JOB_SEEKER` | Upload a PDF CV (`file` part + optional `title`, `summary`, `yearsOfExperience`, `expectedSalary`); PDFBox extracts text and auto-attaches detected skills |
| `GET` | `/api/v1/resumes` | `JOB_SEEKER` | List my active resumes (default first) |
| `GET` | `/api/v1/resumes/{id}` | Owner, receiving `EMPLOYER`, `STAFF`, `ADMIN` | Resume details, skills, and a 1,000-character parsed-text preview |
| `PUT` | `/api/v1/resumes/{id}` | Owner | Update title, summary, experience, expected salary, and replace the skill list |
| `PATCH` | `/api/v1/resumes/{id}/default` | Owner | Make this my default resume (exactly one default per seeker) |
| `POST` | `/api/v1/resumes/{id}/reparse` | Owner | Re-run the skill detector on the stored text and add newly found skills |
| `DELETE` | `/api/v1/resumes/{id}` | Owner | Soft delete (blocked with `409 RESUME_IN_USE` while attached to an in-progress application) |
| `GET` | `/api/v1/resumes/{id}/file` | Owner, receiving `EMPLOYER`, `STAFF`, `ADMIN` | Stream the PDF inline (`application/pdf`, `Cache-Control: no-store`) for preview |

#### Applications (`application/`)

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/applications` | `JOB_SEEKER` | Apply to an `OPEN`, non-expired job with one of my resumes; stores a `match_score` snapshot |
| `GET` | `/api/v1/applications/match-preview?jobId=&resumeId=` | `JOB_SEEKER` | Weighted match score + matched / missing required skills before applying |
| `GET` | `/api/v1/applications/me` | `JOB_SEEKER` | My applications (`status` filter, sort `createdAt/updatedAt/matchScore/status`, pagination `10/20/50/100`) |
| `GET` | `/api/v1/applications/pipeline` | `EMPLOYER` (own jobs), `STAFF`, `ADMIN` (with `jobId`) | Applicant pipeline ranked by `matchScore DESC` (optional `jobId`, `status`) |
| `GET` | `/api/v1/applications/{id}` | Owner seeker or job employer | Detail with status timeline (from `audit_logs`) and live match breakdown |
| `PATCH` | `/api/v1/applications/{id}/status` | Job `EMPLOYER`, `STAFF`, `ADMIN` | Move through the workflow (`{ "status": "REVIEWING", "note": "..." }`) |
| `POST` | `/api/v1/applications/{id}/withdraw` | Owner seeker | Withdraw from any non-terminal state (optional `{ "reason": "..." }`) |

#### Interviews (`interview/`)

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/interviews` | Job `EMPLOYER` | Book an interview for a `SHORTLISTED` application (`409 INTERVIEW_CONFLICT` on overlap) |
| `GET` | `/api/v1/interviews/availability?applicationId=&start=&end=` | Job `EMPLOYER` | Live check of interviewer and candidate availability (`excludeInterviewId` for reschedules) |
| `GET` | `/api/v1/interviews/me` | `JOB_SEEKER`, `EMPLOYER` | Interviews I attend (seeker) or conduct (employer); `status`, `upcoming=true`, pagination |
| `GET` | `/api/v1/interviews/application/{applicationId}` | Owner seeker or job employer | All interview rounds of an application |
| `GET` | `/api/v1/interviews/{id}` | Owner seeker or job employer | Interview details (score/feedback visible to the employer only) |
| `PATCH` | `/api/v1/interviews/{id}/reschedule` | Interviewer | Move to a new conflict-free slot; resets the 24h reminder and re-sends the invite |
| `PATCH` | `/api/v1/interviews/{id}/status` | Interviewer | `COMPLETED` (with `score` 0–100 and `feedback`), `CANCELLED`, or `NO_SHOW` |
| `GET` | `/api/v1/interviews/{id}/ics` | Owner seeker or job employer | Download an RFC 5545 calendar file (`text/calendar`) |

#### Notifications (`notification/`)

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/notifications/stream` | Authenticated | `text/event-stream` (events `connected`, `notification`; comment heartbeat every 25 s) |
| `GET` | `/api/v1/notifications` | Authenticated | My notifications newest first (`unreadOnly=true`, pagination) |
| `GET` | `/api/v1/notifications/unread-count` | Authenticated | `{ "unreadCount": 3 }` for the bell badge |
| `PATCH` | `/api/v1/notifications/{id}/read` | Owner | Mark one notification as read (other users' IDs return `404`) |
| `PATCH` | `/api/v1/notifications/{id}/unread` | Owner | Mark one notification as unread again |
| `PATCH` | `/api/v1/notifications/read-all` | Authenticated | Mark all my notifications as read |

### 7.2 Secure PDF Upload & Auto Skill Parser

An upload is accepted only if all four checks pass, otherwise the API answers `400`/`413` before anything is written to disk:

| Check | Rule | Error code |
| :--- | :--- | :--- |
| Size | `<= 5 MB` (Spring multipart limit + service check) | `413 FILE_TOO_LARGE` |
| Extension | file name ends with `.pdf` | `400 INVALID_FILE_TYPE` |
| MIME type | `application/pdf` | `400 INVALID_FILE_TYPE` |
| Magic bytes | first 5 bytes are `%PDF-` (blocks renamed executables) | `400 INVALID_FILE_SIGNATURE` |

The PDF is then parsed with Apache PDFBox 3 (`PDF_ENCRYPTED`, `PDF_TOO_LONG` > 30 pages, and `PDF_PARSE_FAILED` return `400`), stored under a random UUID name in `UPLOAD_DIR`, and the extracted text is saved in `resumes.parsed_text`. Each taxonomy skill is searched with a case-insensitive regular expression bounded by non-alphanumeric characters, so `Node.js` and `C#` match while `Java` does not match inside `JavaScript`. Names such as `HTML5 / CSS3` are split into aliases; aliases of 2 characters or fewer (`Go`) are matched case-sensitively.

```json
{
  "success": true,
  "message": "Resume uploaded and parsed successfully.",
  "data": {
    "resume": { "id": 51, "title": "Backend CV", "isDefault": true, "hasFile": true, "skills": [ { "skillId": 1, "name": "Java", "proficiencyLevel": 3, "yearsUsed": 0 } ] },
    "detectedSkills": ["Docker", "Java", "MySQL", "Spring Boot"],
    "newlyAddedSkills": ["Docker", "Java", "MySQL", "Spring Boot"]
  }
}
```

### 7.3 Weighted Match Score

```text
MatchScore = 100 x (0.60 x SkillMatch + 0.25 x ExpMatch + 0.15 x SalaryFit)     (0.00 .. 100.00)
SkillMatch = sum(weight x 2 for matched REQUIRED, weight x 1 for matched PREFERRED) / same sum over all job skills
ExpMatch   = min(1, resumeYears / minExperienceYears)      (1 when the job needs no experience)
SalaryFit  = 1 if expectedSalary <= salaryMax, else max(0, 1 - (expected - max) / max)
```

`GET /api/v1/applications/match-preview` and the application detail return the breakdown:

```json
{ "score": 80.00, "skillMatch": 0.6667, "experienceMatch": 1.0, "salaryFit": 1.0,
  "matchedSkills": ["Java"], "missingRequiredSkills": [] }
```

### 7.4 Application State Machine

```text
SUBMITTED -> REVIEWING -> SHORTLISTED -> INTERVIEW_SCHEDULED -> OFFERED -> HIRED
any non-terminal state -> REJECTED   (employer)
any non-terminal state -> WITHDRAWN  (owning job seeker only)
INTERVIEW_SCHEDULED -> SHORTLISTED   (system, when the last scheduled interview is cancelled)
```

- `INTERVIEW_SCHEDULED` is entered only by booking an interview (`POST /api/v1/interviews`).
- `HIRED`, `REJECTED`, and `WITHDRAWN` are final.
- Every response includes `allowedNextStatuses` for the caller, so the UI shows only valid actions.
- Illegal jumps return `409 INVALID_STATUS_TRANSITION`. The attempt is still written to `audit_logs` (`action = INVALID_TRANSITION`) in a separate `REQUIRES_NEW` transaction, so it survives the rollback.

```json
{ "success": false, "errorCode": "INVALID_STATUS_TRANSITION",
  "message": "Cannot change application status from SUBMITTED to HIRED. Allowed next states: [REVIEWING, REJECTED, WITHDRAWN]." }
```

| Error | Status | When |
| :--- | :--- | :--- |
| `DUPLICATE_APPLICATION` | `409` | The seeker already applied to this job (`UNIQUE(job_id, seeker_id)`) |
| `JOB_NOT_OPEN` / `JOB_EXPIRED` | `409` | Job is not `OPEN`, its company is deleted, or the deadline has passed |
| `FORBIDDEN` | `403` | Employer does not own the job, or a seeker accesses another seeker's application |

### 7.5 Interview Conflict Detection

`POST /api/v1/interviews`

```json
{ "applicationId": 12, "scheduledStart": "2026-12-09T14:30:00", "scheduledEnd": "2026-12-09T15:30:00",
  "mode": "ONLINE", "locationOrLink": "https://meet.google.com/jobfit-demo" }
```

Times are local wall-clock times in `APP_TIMEZONE` (default `Asia/Ho_Chi_Minh`). The rules are checked in this order:

1. The caller is the employer who owns the job (`403`).
2. The application is `SHORTLISTED` (first round) or `INTERVIEW_SCHEDULED` (next round). Otherwise `409 APPLICATION_NOT_SHORTLISTED`.
3. The start is in the future (`400 INTERVIEW_IN_PAST`), the end is after the start (`400 INVALID_INTERVIEW_TIME`), the slot lasts 15 min to 8 h (`400 INVALID_INTERVIEW_DURATION`), and the start is at most 180 days ahead.
4. The meeting details match the mode: `ONLINE` needs an `http(s)://` link, `PHONE` needs a phone number.
5. The interviewer's and the candidate's user rows are locked (`SELECT ... FOR UPDATE`, in ascending ID order). This serializes concurrent bookings.
6. Overlap test against `SCHEDULED` interviews of both the interviewer and the candidate: `existing_start < new_end AND existing_end > new_start`. Back-to-back slots are allowed.

```json
{ "success": false, "errorCode": "INTERVIEW_CONFLICT",
  "message": "The interviewer already has an interview from 09/12/2026 14:00 to 15:00. Please choose another time." }
```

When the booking succeeds:

- The application moves to `INTERVIEW_SCHEDULED`.
- The candidate receives an SSE notification and an email with the `.ics` invite attached.
- An audit entry is written.

Cancelling the last scheduled round moves the application back to `SHORTLISTED`.

### 7.6 `.ics` Export & 24h Reminder

- **`.ics` files.** They follow RFC 5545: CRLF line endings, lines folded at 75 octets, escaped TEXT values, and UTC `DTSTART`/`DTEND`. The UID is stable (`interview-{id}@jobfit.vn`) and `SEQUENCE` increases on every reschedule. Each event has a 30-minute `VALARM`. Cancelled interviews use `METHOD:CANCEL`.
- **24h reminder.** `InterviewReminderScheduler` runs hourly (`INTERVIEW_REMINDER_CRON`, default `0 0 * * * *`). It reminds both the candidate and the interviewer about every `SCHEDULED` interview that starts within the next 24 h, through SSE and email. It then sets `reminder_sent = 1`, so each interview is reminded only once.

### 7.7 Real-Time Notifications (SSE) & Email

- **Connecting.** `GET /api/v1/notifications/stream` needs the normal `Authorization: Bearer` header. The frontend reads it with `fetch()` streaming, so the JWT never appears in a URL. Each user may keep up to 5 connections, one per tab. A stream lasts 30 minutes, then the client reconnects.
- **Event format.**

  ```text
  event: connected
  data: {"unreadCount":3}

  event: notification
  data: {"id":42,"type":"APPLICATION_STATUS","title":"Application update: Java Developer","message":"Your application ... is now SHORTLISTED.","referenceType":"APPLICATION","referenceId":12,"read":false,"createdAt":"2026-12-08T17:05:00"}

  :heartbeat
  ```

- **Commit safety.** Notifications are saved inside the business transaction. They are pushed over SSE and emailed only after that transaction commits, so a rolled-back change never notifies anyone.
- **Email.** Emails are sent `@Async`. SMTP failures are logged and do not affect the API response. With `MAIL_ENABLED=false`, the server only logs the recipient and subject.
- **Notification triggers:**
  - A new application notifies the employer.
  - Every status change notifies the seeker.
  - A withdrawal notifies the employer.
  - Interview scheduled, rescheduled, or cancelled notifies the candidate.
  - The 24h reminder notifies both the candidate and the interviewer.

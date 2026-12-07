# JobFit — Employment Agency & Smart Recruitment Platform

**JobFit** (Topic Q — Employment Agency) is a full-stack employment agency and smart recruitment web application designed to eliminate manual hiring bottlenecks for small and medium employment agencies. It connects **Job Seekers**, **Employers**, **Agency Staff**, and **Administrators** through role-based workflows, weighted job-candidate matching, PDF CV auto-parsing, conflict-free interview scheduling, real-time Server-Sent Events (SSE) notifications, and a comprehensive audit trail.

---

## 1. Team Members & Roles (Section G01_Lab02)

| Member | Student ID | Role & Ownership |
| :--- | :--- | :--- |
| **Phạm Gia Huy** *(Team Lead)* | `ITCSIU24034` | MySQL 8.0 Database Schema & Seed Data, Docker & Cloud HTTPS Deployment, Backend `common/`, `config/` (JWT, Bucket4j Rate Limit, CSP/Security Headers, OpenAPI), `auth/`, `admin/` (User Management & Audit Trail), Frontend App Shell, Auth & Admin UI. |
| **Giáp Đăng Khoa** | `ITCSIU24041` | Backend `company/`, `skill/`, `job/` (CRUD, Fulltext Search, Staff Moderation, Weighted Match Score, Recommendation Engine, Job Expiration Scheduler), Frontend Job Board, Employer Portal, Staff Moderation & Admin Skills UI. |
| **Lê Tấn Thịnh** | `ITCSIU22239` | Backend `resume/` (PDF Upload & Apache PDFBox Auto-Parser), `application/` (State Machine), `interview/` (Conflict Detection, `.ics` Export, 24h Reminder), `notification/` (SSE Stream & Async SMTP Email), Frontend Candidate Pipeline, Resume Manager & Interview Scheduler UI. |

---

## 2. Technology Stack & Versions

| Layer | Technologies |
| :--- | :--- |
| **Backend** | Java 21 (compatible with Java 17), Spring Boot `3.3.5`, Maven `3.9+`, Spring Web, Spring Data JPA (Hibernate), Spring Security 6, JJWT `0.12.6`, Bean Validation (`jakarta.validation`), Bucket4j `8.10.1`, Jsoup `1.18.1`, Apache PDFBox `3.0.3`, SpringDoc OpenAPI `2.6.0` |
| **Database** | MySQL `8.0.36+` (`ENGINE=InnoDB`, `CHARSET=utf8mb4`, `COLLATE=utf8mb4_unicode_ci`) with 3NF schema, `CHECK` constraints, `JSON`, `FULLTEXT`, and composite indexes |
| **Frontend** | React `18.3`, Vite `5.4`, TypeScript `5.6`, Tailwind CSS `3.4` (custom Indigo `#1E3A8A` / Emerald `#059669` / Slate corporate theme), React Router `v6`, Axios, React Hook Form + Zod, Lucide React, React Hot Toast |
| **Infrastructure** | Docker & Docker Compose, Nginx reverse proxy (REST + SSE EventStream support), TLS/HTTPS via Let's Encrypt in production |

---

## 3. Prerequisites

Ensure the following tools are installed on your machine before running JobFit locally:

- **Option A — Docker (Recommended):**
  - Docker Desktop `24.0+` (with Docker Compose v2)
- **Option B — Manual Local Development:**
  - Java Development Kit (JDK) `17` or `21`
  - Apache Maven `3.9+`
  - Node.js `18.18+` (or `20+` LTS) & npm `9+`
  - MySQL Server `8.0.36+`

---

## 4. Step-by-Step Setup Instructions

### 4.1 Clone the Repository

```bash
git clone https://github.com/Huy-IU-2k6/JobFit-web.git
cd JobFit-web
```

### 4.2 Configure Environment Variables

Copy `.env.example` to `.env` in the repository root and update the placeholder values (never commit `.env` to Git):

```bash
cp .env.example .env
```

---

## 5. Environment Variables

| Variable | Description | Example / Default |
| :--- | :--- | :--- |
| `MYSQL_ROOT_PASSWORD` | Root password for MySQL container | `change_me_root_password` |
| `MYSQL_DATABASE` | MySQL database name | `jobfit_db` |
| `MYSQL_USER` | Application database user | `jobfit_user` |
| `MYSQL_PASSWORD` | Application database password | `change_me_db_password` |
| `MYSQL_PORT` | Host port mapped to MySQL `3306` | `3306` |
| `SPRING_PROFILES_ACTIVE` | Active Spring profile (`dev` or `prod`) | `dev` |
| `SERVER_PORT` | Spring Boot HTTP port | `8080` |
| `DB_URL` | JDBC connection URL for MySQL 8.0 | `jdbc:mysql://localhost:3306/jobfit_db?...` |
| `DB_USERNAME` | JDBC username | `jobfit_user` |
| `DB_PASSWORD` | JDBC password | `change_me_db_password` |
| `JWT_SECRET` | HS256 signing key (minimum 32 characters) | *(set random 256-bit key)* |
| `JWT_ACCESS_EXPIRATION_MS` | Access token TTL in milliseconds (15 min) | `900000` |
| `JWT_REFRESH_EXPIRATION_MS` | Refresh token TTL in milliseconds (7 days) | `604800000` |
| `CORS_ALLOWED_ORIGINS` | Comma-separated allowed browser origins | `http://localhost:5173,http://localhost` |
| `UPLOAD_DIR` | Persistent storage directory for PDF resumes | `./uploads/resumes` |
| `MAX_UPLOAD_SIZE` | Maximum allowed file upload size | `5MB` |
| `MAIL_HOST` / `MAIL_PORT` | SMTP host and port (optional in dev) | `smtp.gmail.com` / `587` |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | SMTP credentials (optional in dev) | *(leave blank if `MAIL_ENABLED=false`)* |
| `MAIL_ENABLED` | Toggle outbound SMTP delivery | `false` |
| `LOG_DIR` | Directory for rolling Logback log files | `./logs` |
| `FRONTEND_PORT` | Host port mapped to Nginx frontend container | `80` |
| `VITE_API_BASE_URL` | Base API path used by Axios in frontend | `/api/v1` |

---

## 6. How to Run Locally

### Option A: Full Stack with Docker Compose (Recommended)

```bash
docker compose up --build
```

MySQL 8.0 automatically initializes `database/schema.sql` and `database/seed-data.sql` on first startup.

- **Frontend UI:** `http://localhost`
- **Backend REST API:** `http://localhost:8080/api/v1`
- **Swagger / OpenAPI UI:** `http://localhost:8080/swagger-ui.html`

### Option B: Manual Local Run (Backend + Frontend + Local MySQL)

1. **Initialize MySQL 8.0 database:**
   ```bash
   mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS jobfit_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
   mysql -u root -p jobfit_db < database/schema.sql
   mysql -u root -p jobfit_db < database/seed-data.sql
   ```
2. **Start Spring Boot Backend:**
   ```bash
   cd backend
   mvn spring-boot:run -Dspring-boot.run.profiles=dev
   ```
3. **Start React + Vite Frontend:**
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
   Open `http://localhost:5173` in your browser.

---

## 7. How to Run Tests

### Backend Unit & Integration Tests

```bash
cd backend
mvn clean test
```

### Frontend Type Check & Production Build

```bash
cd frontend
npm run lint
npm run build
```

---

## 8. Live Demo URL

- **Production HTTPS URL:** `https://jobfit-demo.example.com` *(placeholder — will be updated upon cloud HTTPS deployment milestone)*
- **Swagger API Documentation:** `https://jobfit-demo.example.com/swagger-ui.html` *(placeholder)*

---

## 9. Demo Test Accounts

All 4 accounts are pre-seeded in `database/seed-data.sql` with BCrypt (strength 10) password hashes:

| Role | Email | Password | Primary Capabilities |
| :--- | :--- | :--- | :--- |
| **Admin** | `admin@jobfit.vn` | `Admin123!` | Full user CRUD, role/status management, audit log inspection, skill taxonomy |
| **Staff** | `staff@jobfit.vn` | `Staff123!` | Company verification, job posting moderation (approve/reject) |
| **Employer** | `hr@techviet.vn` | `Employer123!` | Manage TechViet Solutions company & jobs, review applicants, schedule interviews |
| **Job Seeker** | `seeker@jobfit.vn` | `Seeker123!` | Search/filter jobs, upload & parse PDF resumes, apply, track interviews |

---

## 10. Known Issues & Limitations

- **Analytics Charts & PDF/Excel Reporting:** Intentionally excluded from project scope per the approved project proposal.
- **Email Delivery in Local Dev:** When `MAIL_ENABLED=false` (default in `.env.example`), verification tokens and notification emails are logged safely without connecting to an external SMTP server.
- **Modular Team Development:** Teammate feature packages (`company/`, `skill/`, `job/`, `resume/`, `application/`, `interview/`, `notification/`) are scaffolded as independent modules and merged via pull requests across the team sprint.

---

## 11. Screenshots of Main Features

> *Screenshots will be added after full-stack UI integration and responsive verification (`1920x1080`, `768x1024`, `375x667`).*

| View | Screenshot |
| :--- | :--- |
| Login & Multi-Step Registration | `docs/screenshots/auth-login.png` *(placeholder)* |
| Admin User Management Dashboard | `docs/screenshots/admin-users.png` *(placeholder)* |
| Audit Trail & JSON Diff Viewer | `docs/screenshots/admin-audit-logs.png` *(placeholder)* |
| Mobile Responsive Drawer (`375x667`) | `docs/screenshots/mobile-responsive.png` *(placeholder)* |

---

## 12. Repository Structure & Additional Docs

- [`database/schema.sql`](database/schema.sql) — 14-table 3NF MySQL 8.0 InnoDB schema
- [`database/seed-data.sql`](database/seed-data.sql) — ~330 realistic Vietnamese tech recruitment records
- [`database/ER-diagram.png`](database/ER-diagram.png) — Entity-Relationship Diagram (Crow's Foot notation)
- [`docs/API.md`](docs/API.md) — REST API conventions, endpoints, and error codes
- [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md) — Docker & HTTPS production deployment guide
- [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md) — Git workflow, Conventional Commits, and coding standards
- [`backend/README.md`](backend/README.md) — Backend architecture & local commands
- [`frontend/README.md`](frontend/README.md) — Frontend architecture & local commands

## License

This project is licensed under the [MIT License](LICENSE).

# Contributing & Coding Standards — JobFit

This document defines the Git workflow, module boundaries, and code quality standards for the JobFit team (`G01_Lab02`).

---

## 1. Git Branching & Pull Request Protocol

- **`main` is protected:** Never commit or push directly to `main`.
- **Branch naming:**
  - Feature branches: `feature/<short-kebab-description>` (e.g., `feature/auth-jwt-security`)
  - Bug fixes: `bugfix/<short-kebab-description>` (e.g., `bugfix/login-rate-limit`)
  - Documentation: `docs/<short-kebab-description>`
- **Pull Requests:**
  - Every branch is merged into `main` via a Pull Request after verification (`mvn clean test` and `npm run build` must pass).
  - Pull latest `origin/main` before branching for the next milestone.

---

## 2. Conventional Commits (Atomic Commits)

Follow [Conventional Commits](https://www.conventionalcommits.org/) strictly with small, atomic commits (minimum 20+ meaningful commits per member):

```text
<type>(<scope>): <concise imperative summary>
```

Allowed types: `feat`, `fix`, `chore`, `docs`, `refactor`, `test`, `style`, `perf`.

Examples:
- `feat(db): create MySQL 8.0 3NF schema with 14 tables and indexes`
- `feat(auth): implement stateless JWT service and refresh token rotation`
- `test(auth): add unit tests for BCrypt hashing and login rate limiter`
- `docs(api): document admin user filtering and audit log endpoints`

---

## 3. Package Ownership (Zero Merge Conflicts)

| Member | Backend Packages (`com.jobfit.*`) | Frontend Modules (`frontend/src/*`) |
| :--- | :--- | :--- |
| **Phạm Gia Huy** | `common/`, `config/`, `auth/`, `admin/` | `api/axiosClient.ts`, `context/AuthContext.tsx`, `components/`, `pages/auth/`, `pages/admin/` |
| **Giáp Đăng Khoa** | `company/`, `skill/`, `job/` | Job Board, Job Detail, Employer Company/Jobs, Staff Moderation, Admin Skills |
| **Lê Tấn Thịnh** | `resume/`, `application/`, `interview/`, `notification/` | Resume Manager, Applications Timeline, Interviews & `.ics`, SSE Notifications |

---

## 4. Code Quality Standards

- **Zero Secrets in Git:** Never commit `.env`, API keys, database passwords, or private tokens.
- **Zero `TODO` or Dead Code:** Remove unused imports, commented-out code blocks, and placeholder `TODO` comments before opening a PR.
- **Database Strictness:** Strictly MySQL 8.0+ (`InnoDB`, `utf8mb4_unicode_ci`). Never use PostgreSQL-only syntax (`JSONB`, `tsvector`, `SERIAL`, `ILIKE`) or MySQL `ENUM` (use `VARCHAR` + `CHECK`).
- **SQL Injection & XSS Safety:** 100% parameterized JPA/JPQL/Native queries; sanitize user-provided free text with Jsoup on the backend and rely on React JSX escaping on the frontend.
- **Documentation:** Write JavaDoc on public service/controller methods and JSDoc on shared frontend utilities/hooks. Use concise inline comments to explain non-obvious business rules.
- **Formatting:**
  - Java: 4-space indentation, 120-character line limit, Google Java Style naming (`camelCase` methods/fields, `PascalCase` classes, `UPPER_SNAKE_CASE` constants).
  - TypeScript/React: 2-space indentation, strict TypeScript (`strict: true`), functional components with explicit prop interfaces.

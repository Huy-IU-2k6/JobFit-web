# JobFit Deployment Guide

This guide covers containerized local deployment via Docker Compose and HTTPS production deployment on a cloud VM (e.g., DigitalOcean, AWS EC2, GCP Compute Engine, Oracle Cloud, or Railway).

---

## 1. Docker Compose Architecture

`docker-compose.yml` orchestrates three isolated containers on a private bridge network (`jobfit-net`):

1. **`mysql` (`mysql:8.0`)**
   - Uses `utf8mb4` / `utf8mb4_unicode_ci` and InnoDB.
   - Auto-mounts `database/schema.sql` (`01-schema.sql`) and `database/seed-data.sql` (`02-seed-data.sql`) into `/docker-entrypoint-initdb.d/`.
   - Persists database files in the named volume `mysql_data`.
   - Exposes a healthcheck (`mysqladmin ping`) so `backend` waits until MySQL is ready.
2. **`backend` (Spring Boot 3.3 JAR on Eclipse Temurin JRE)**
   - Multi-stage Maven build -> lightweight runtime JRE image.
   - Reads all database, JWT, CORS, and SMTP settings from environment variables.
   - Mounts persistent volume `resume_uploads` at `/uploads/resumes` and `backend_logs` at `/logs`.
3. **`frontend` (React 18 Static SPA + Nginx)**
   - Multi-stage Node build -> lightweight `nginx:1.27-alpine` image.
   - Serves React SPA with HTML5 History fallback (`try_files $uri $uri/ /index.html`).
   - Proxies `/api/v1/` to `http://backend:8080/api/v1/` with SSE-safe streaming directives (`proxy_buffering off`, `proxy_cache off`, `proxy_read_timeout 3600s`).

---

## 2. Local Containerized Startup

```bash
cp .env.example .env
# Edit .env and set strong passwords + a 32+ character JWT_SECRET
docker compose up --build -d
docker compose ps
```

Verify health:
- Frontend: `http://localhost`
- Backend Swagger UI: `http://localhost:8080/swagger-ui.html`

Stop and clean up:
```bash
docker compose down
# To also wipe DB volumes and re-run schema.sql + seed-data.sql:
docker compose down -v
```

---

## 3. Production Cloud HTTPS Deployment (Ubuntu VM + Let's Encrypt)

1. **Provision VM & Firewall:**
   - Open ports `22` (SSH), `80` (HTTP redirect & ACME challenge), and `443` (HTTPS). Keep `3306` and `8080` closed to the public internet.
2. **Install Docker Engine & Compose Plugin:**
   ```bash
   curl -fsSL https://get.docker.com | sh
   sudo usermod -aG docker $USER
   ```
3. **Configure Production `.env`:**
   - Set `SPRING_PROFILES_ACTIVE=prod`
   - Generate a cryptographically strong 256-bit `JWT_SECRET`:
     ```bash
     openssl rand -base64 48
     ```
   - Set `CORS_ALLOWED_ORIGINS=https://your-domain.com`
   - Set strong unique `MYSQL_ROOT_PASSWORD` and `MYSQL_PASSWORD`
4. **Enable HTTPS with Certbot (Let's Encrypt) or Reverse Proxy (Caddy/Nginx):**
   - Terminate TLS 1.2/1.3 at the host Nginx or Caddy reverse proxy pointing to `127.0.0.1:${FRONTEND_PORT}`.
   - Enforce HTTP -> HTTPS 301 redirect and HSTS (`Strict-Transport-Security: max-age=31536000; includeSubDomains`).
   - Verify SSE endpoints keep `proxy_buffering off` at the outer TLS proxy as well.
5. **Backups & Log Monitoring:**
   - Daily `mysqldump` cron job compressed to off-host storage.
   - Spring Boot Logback automatically rotates application logs by size (10 MB) and time (30 days retention, 300 MB total cap).

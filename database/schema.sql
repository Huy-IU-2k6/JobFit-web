-- ============================================================================
-- JobFit — Employment Agency & Smart Recruitment Platform (Topic Q)
-- Database Engine : Strictly MySQL 8.0.36+ (InnoDB, utf8mb4_unicode_ci)
-- Normalization   : 3NF (11 Core Tables + 3 Junction Tables = 14 Tables)
-- Intentional Denormalization:
--   applications.match_score stores a point-in-time snapshot of the weighted
--   match score at application submission so historical rankings remain
--   immutable even if job/resume skills are later edited, and supports fast
--   indexed sorting via idx_app_ranking.
-- ============================================================================

SET NAMES utf8mb4;
SET CHARACTER SET utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS saved_jobs;
DROP TABLE IF EXISTS resume_skills;
DROP TABLE IF EXISTS job_skills;
DROP TABLE IF EXISTS saved_searches;
DROP TABLE IF EXISTS audit_logs;
DROP TABLE IF EXISTS notifications;
DROP TABLE IF EXISTS interviews;
DROP TABLE IF EXISTS applications;
DROP TABLE IF EXISTS resumes;
DROP TABLE IF EXISTS jobs;
DROP TABLE IF EXISTS skills;
DROP TABLE IF EXISTS companies;
DROP TABLE IF EXISTS refresh_tokens;
DROP TABLE IF EXISTS users;

SET FOREIGN_KEY_CHECKS = 1;

-- ============================================================================
-- 1. USERS (Core — 4 RBAC Roles: ADMIN, STAFF, EMPLOYER, JOB_SEEKER)
-- ============================================================================
CREATE TABLE users (
    id                            BIGINT       NOT NULL AUTO_INCREMENT,
    email                         VARCHAR(255) NOT NULL,
    password_hash                 VARCHAR(255) NOT NULL,
    full_name                     VARCHAR(150) NOT NULL,
    phone                         VARCHAR(25)  NULL,
    role                          VARCHAR(20)  NOT NULL DEFAULT 'JOB_SEEKER',
    is_active                     TINYINT(1)   NOT NULL DEFAULT 1,
    email_verified                TINYINT(1)   NOT NULL DEFAULT 0,
    email_verification_token      VARCHAR(128) NULL,
    email_verification_expires_at DATETIME     NULL,
    created_at                    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    created_by                    BIGINT       NULL,
    updated_by                    BIGINT       NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email),
    UNIQUE KEY uk_users_verification_token (email_verification_token),
    KEY idx_users_admin_filter (role, is_active, email_verified, created_at DESC),
    KEY idx_users_full_name (full_name),
    CONSTRAINT chk_users_role CHECK (role IN ('ADMIN', 'STAFF', 'EMPLOYER', 'JOB_SEEKER')),
    CONSTRAINT chk_users_is_active CHECK (is_active IN (0, 1)),
    CONSTRAINT chk_users_email_verified CHECK (email_verified IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 2. REFRESH_TOKENS (Core — Revocable Hashed JWT Refresh Tokens)
-- ============================================================================
CREATE TABLE refresh_tokens (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    expires_at DATETIME     NOT NULL,
    revoked    TINYINT(1)   NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refresh_tokens_hash (token_hash),
    KEY idx_refresh_tokens_user_id (user_id),
    KEY idx_refresh_tokens_user_revoked (user_id, revoked, expires_at),
    CONSTRAINT chk_refresh_tokens_revoked CHECK (revoked IN (0, 1)),
    CONSTRAINT fk_refresh_tokens_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 3. COMPANIES (Core — Employer Organizations with Verification & Soft Delete)
-- ============================================================================
CREATE TABLE companies (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    employer_id         BIGINT       NOT NULL,
    name                VARCHAR(200) NOT NULL,
    tax_code            VARCHAR(50)  NOT NULL,
    industry            VARCHAR(120) NOT NULL,
    company_size        VARCHAR(30)  NOT NULL DEFAULT 'SME_51_200',
    location            VARCHAR(150) NOT NULL,
    website             VARCHAR(255) NULL,
    description         TEXT         NULL,
    verification_status VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    is_deleted          TINYINT(1)   NOT NULL DEFAULT 0,
    created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    created_by          BIGINT       NULL,
    updated_by          BIGINT       NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_companies_tax_code (tax_code),
    KEY idx_companies_employer_id (employer_id),
    KEY idx_companies_verification (verification_status, is_deleted),
    CONSTRAINT chk_companies_size CHECK (
        company_size IN ('STARTUP_1_50', 'SME_51_200', 'MID_201_1000', 'ENTERPRISE_1000_PLUS')
    ),
    CONSTRAINT chk_companies_verification_status CHECK (
        verification_status IN ('PENDING', 'VERIFIED', 'REJECTED')
    ),
    CONSTRAINT chk_companies_is_deleted CHECK (is_deleted IN (0, 1)),
    CONSTRAINT fk_companies_employer
        FOREIGN KEY (employer_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 4. SKILLS (Core — Normalized Technical & Soft Skill Taxonomy)
-- ============================================================================
CREATE TABLE skills (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(100) NOT NULL,
    category    VARCHAR(30)  NOT NULL,
    description VARCHAR(500) NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    created_by  BIGINT       NULL,
    updated_by  BIGINT       NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_skills_name (name),
    KEY idx_skills_category (category),
    CONSTRAINT chk_skills_category CHECK (
        category IN ('BACKEND', 'FRONTEND', 'DATABASE', 'DEVOPS', 'DATA', 'MOBILE', 'QA', 'SOFT_SKILL')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 5. JOBS (Core — Job Postings with Fulltext Index, Moderation & Soft Delete)
-- ============================================================================
CREATE TABLE jobs (
    id                   BIGINT        NOT NULL AUTO_INCREMENT,
    company_id           BIGINT        NOT NULL,
    title                VARCHAR(200)  NOT NULL,
    slug                 VARCHAR(255)  NOT NULL,
    description          TEXT          NOT NULL,
    job_type             VARCHAR(20)   NOT NULL DEFAULT 'FULL_TIME',
    work_mode            VARCHAR(20)   NOT NULL DEFAULT 'HYBRID',
    salary_min           DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    salary_max           DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    min_experience_years INT           NOT NULL DEFAULT 0,
    location             VARCHAR(150)  NOT NULL,
    status               VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    deadline             DATE          NOT NULL,
    is_deleted           TINYINT(1)    NOT NULL DEFAULT 0,
    created_at           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    created_by           BIGINT        NULL,
    updated_by           BIGINT        NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_jobs_slug (slug),
    KEY idx_jobs_company_id (company_id),
    KEY idx_jobs_search (status, is_deleted, work_mode, location, deadline),
    FULLTEXT KEY idx_jobs_fulltext (title, description),
    CONSTRAINT chk_jobs_type CHECK (job_type IN ('FULL_TIME', 'PART_TIME', 'CONTRACT', 'INTERNSHIP')),
    CONSTRAINT chk_jobs_work_mode CHECK (work_mode IN ('ONSITE', 'HYBRID', 'REMOTE')),
    CONSTRAINT chk_jobs_salary_min CHECK (salary_min >= 0),
    CONSTRAINT chk_jobs_salary_range CHECK (salary_max >= salary_min),
    CONSTRAINT chk_jobs_min_exp CHECK (min_experience_years >= 0),
    CONSTRAINT chk_jobs_status CHECK (
        status IN ('DRAFT', 'PENDING', 'OPEN', 'CLOSED', 'EXPIRED', 'REJECTED')
    ),
    CONSTRAINT chk_jobs_is_deleted CHECK (is_deleted IN (0, 1)),
    CONSTRAINT fk_jobs_company
        FOREIGN KEY (company_id) REFERENCES companies (id)
        ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 6. RESUMES (Core — Candidate CVs with PDF Storage, Parsed Text & Soft Delete)
-- ============================================================================
CREATE TABLE resumes (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    seeker_id           BIGINT        NOT NULL,
    title               VARCHAR(200)  NOT NULL,
    summary             TEXT          NULL,
    years_of_experience INT           NOT NULL DEFAULT 0,
    expected_salary     DECIMAL(12,2) NULL,
    file_name           VARCHAR(255)  NULL,
    file_url            VARCHAR(500)  NULL,
    parsed_text         LONGTEXT      NULL,
    is_default          TINYINT(1)    NOT NULL DEFAULT 0,
    is_deleted          TINYINT(1)    NOT NULL DEFAULT 0,
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    created_by          BIGINT        NULL,
    updated_by          BIGINT        NULL,
    PRIMARY KEY (id),
    KEY idx_resumes_seeker_id (seeker_id),
    KEY idx_resumes_seeker_default (seeker_id, is_default, is_deleted),
    CONSTRAINT chk_resumes_exp CHECK (years_of_experience >= 0),
    CONSTRAINT chk_resumes_expected_salary CHECK (expected_salary IS NULL OR expected_salary >= 0),
    CONSTRAINT chk_resumes_is_default CHECK (is_default IN (0, 1)),
    CONSTRAINT chk_resumes_is_deleted CHECK (is_deleted IN (0, 1)),
    CONSTRAINT fk_resumes_seeker
        FOREIGN KEY (seeker_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 7. APPLICATIONS (Core — Candidate Submissions with Match Score Snapshot)
-- ============================================================================
CREATE TABLE applications (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    job_id        BIGINT       NOT NULL,
    seeker_id     BIGINT       NOT NULL,
    resume_id     BIGINT       NOT NULL,
    cover_letter  TEXT         NULL,
    match_score   DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    status        VARCHAR(30)  NOT NULL DEFAULT 'SUBMITTED',
    reviewed_by   BIGINT       NULL,
    employer_note TEXT         NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    created_by    BIGINT       NULL,
    updated_by    BIGINT       NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_applications_job_seeker (job_id, seeker_id),
    KEY idx_applications_job_id (job_id),
    KEY idx_applications_seeker_id (seeker_id),
    KEY idx_applications_resume_id (resume_id),
    KEY idx_applications_reviewed_by (reviewed_by),
    KEY idx_app_ranking (job_id, status, match_score DESC),
    CONSTRAINT chk_applications_match_score CHECK (match_score >= 0.00 AND match_score <= 100.00),
    CONSTRAINT chk_applications_status CHECK (
        status IN (
            'SUBMITTED', 'REVIEWING', 'SHORTLISTED', 'INTERVIEW_SCHEDULED',
            'OFFERED', 'HIRED', 'REJECTED', 'WITHDRAWN'
        )
    ),
    CONSTRAINT fk_applications_job
        FOREIGN KEY (job_id) REFERENCES jobs (id)
        ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_applications_seeker
        FOREIGN KEY (seeker_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_applications_resume
        FOREIGN KEY (resume_id) REFERENCES resumes (id)
        ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_applications_reviewer
        FOREIGN KEY (reviewed_by) REFERENCES users (id)
        ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 8. INTERVIEWS (Core — Scheduling with Interval Conflict Detection Index)
-- ============================================================================
CREATE TABLE interviews (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    application_id   BIGINT       NOT NULL,
    interviewer_id   BIGINT       NOT NULL,
    scheduled_start  DATETIME     NOT NULL,
    scheduled_end    DATETIME     NOT NULL,
    mode             VARCHAR(20)  NOT NULL DEFAULT 'ONLINE',
    location_or_link VARCHAR(500) NOT NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'SCHEDULED',
    reminder_sent    TINYINT(1)   NOT NULL DEFAULT 0,
    score            DECIMAL(5,2) NULL,
    feedback         TEXT         NULL,
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    created_by       BIGINT       NULL,
    updated_by       BIGINT       NULL,
    PRIMARY KEY (id),
    KEY idx_interviews_application_id (application_id),
    KEY idx_interviews_interviewer_id (interviewer_id),
    KEY idx_interview_conflict (interviewer_id, status, scheduled_start, scheduled_end),
    CONSTRAINT chk_interviews_time_range CHECK (scheduled_end > scheduled_start),
    CONSTRAINT chk_interviews_mode CHECK (mode IN ('ONLINE', 'ONSITE', 'PHONE')),
    CONSTRAINT chk_interviews_status CHECK (
        status IN ('SCHEDULED', 'COMPLETED', 'CANCELLED', 'NO_SHOW')
    ),
    CONSTRAINT chk_interviews_reminder_sent CHECK (reminder_sent IN (0, 1)),
    CONSTRAINT chk_interviews_score CHECK (score IS NULL OR (score >= 0.00 AND score <= 100.00)),
    CONSTRAINT fk_interviews_application
        FOREIGN KEY (application_id) REFERENCES applications (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_interviews_interviewer
        FOREIGN KEY (interviewer_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 9. NOTIFICATIONS (Core — Real-Time SSE & Persistent In-App Notifications)
-- ============================================================================
CREATE TABLE notifications (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    user_id        BIGINT       NOT NULL,
    type           VARCHAR(40)  NOT NULL,
    title          VARCHAR(200) NOT NULL,
    message        TEXT         NOT NULL,
    reference_type VARCHAR(50)  NULL,
    reference_id   BIGINT       NULL,
    is_read        TINYINT(1)   NOT NULL DEFAULT 0,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_notifications_user_id (user_id),
    KEY idx_notif_unread (user_id, is_read, created_at DESC),
    CONSTRAINT chk_notifications_type CHECK (
        type IN (
            'JOB_APPROVED', 'JOB_REJECTED', 'APPLICATION_RECEIVED',
            'APPLICATION_STATUS', 'INTERVIEW_SCHEDULED', 'INTERVIEW_REMINDER', 'SYSTEM'
        )
    ),
    CONSTRAINT chk_notifications_is_read CHECK (is_read IN (0, 1)),
    CONSTRAINT fk_notifications_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 10. AUDIT_LOGS (Core — Immutable JSON Trail for Security & Admin Operations)
-- ============================================================================
CREATE TABLE audit_logs (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    actor_id    BIGINT      NULL,
    entity_name VARCHAR(60) NOT NULL,
    entity_id   BIGINT      NULL,
    action      VARCHAR(40) NOT NULL,
    old_data    JSON        NULL,
    new_data    JSON        NULL,
    ip_address  VARCHAR(45) NULL,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_audit_logs_actor_id (actor_id),
    KEY idx_audit_lookup (entity_name, action, actor_id, created_at DESC),
    CONSTRAINT fk_audit_logs_actor
        FOREIGN KEY (actor_id) REFERENCES users (id)
        ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 11. SAVED_SEARCHES (Core — Saved Multi-Criteria Filter Presets as JSON)
-- ============================================================================
CREATE TABLE saved_searches (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    name          VARCHAR(120) NOT NULL,
    criteria_json JSON         NOT NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_saved_searches_user_id (user_id),
    CONSTRAINT fk_saved_searches_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 12. JOB_SKILLS (Junction N-N: jobs <-> skills with requirement weight)
-- ============================================================================
CREATE TABLE job_skills (
    job_id           BIGINT      NOT NULL,
    skill_id         BIGINT      NOT NULL,
    requirement_type VARCHAR(20) NOT NULL DEFAULT 'REQUIRED',
    weight           TINYINT     NOT NULL DEFAULT 3,
    PRIMARY KEY (job_id, skill_id),
    KEY idx_job_skills_skill_id (skill_id),
    CONSTRAINT chk_job_skills_req_type CHECK (requirement_type IN ('REQUIRED', 'PREFERRED')),
    CONSTRAINT chk_job_skills_weight CHECK (weight BETWEEN 1 AND 5),
    CONSTRAINT fk_job_skills_job
        FOREIGN KEY (job_id) REFERENCES jobs (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_job_skills_skill
        FOREIGN KEY (skill_id) REFERENCES skills (id)
        ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 13. RESUME_SKILLS (Junction N-N: resumes <-> skills with proficiency)
-- ============================================================================
CREATE TABLE resume_skills (
    resume_id         BIGINT       NOT NULL,
    skill_id          BIGINT       NOT NULL,
    proficiency_level TINYINT      NOT NULL DEFAULT 3,
    years_used        DECIMAL(4,1) NOT NULL DEFAULT 0.0,
    PRIMARY KEY (resume_id, skill_id),
    KEY idx_resume_skills_skill_id (skill_id),
    CONSTRAINT chk_resume_skills_proficiency CHECK (proficiency_level BETWEEN 1 AND 5),
    CONSTRAINT chk_resume_skills_years_used CHECK (years_used >= 0),
    CONSTRAINT fk_resume_skills_resume
        FOREIGN KEY (resume_id) REFERENCES resumes (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_resume_skills_skill
        FOREIGN KEY (skill_id) REFERENCES skills (id)
        ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 14. SAVED_JOBS (Junction N-N: users (job seekers) <-> jobs bookmarks)
-- ============================================================================
CREATE TABLE saved_jobs (
    seeker_id BIGINT       NOT NULL,
    job_id    BIGINT       NOT NULL,
    saved_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    note      VARCHAR(500) NULL,
    PRIMARY KEY (seeker_id, job_id),
    KEY idx_saved_jobs_job_id (job_id),
    CONSTRAINT fk_saved_jobs_seeker
        FOREIGN KEY (seeker_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_saved_jobs_job
        FOREIGN KEY (job_id) REFERENCES jobs (id)
        ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

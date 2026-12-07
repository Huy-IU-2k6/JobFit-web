import { Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/AppLayout';
import { ProtectedRoute } from '@/components/ProtectedRoute';
import { AuthProvider } from '@/context/AuthContext';
import { AdminUsersPage } from '@/pages/admin/AdminUsersPage';
import { AuditLogsPage } from '@/pages/admin/AuditLogsPage';
import { LoginPage } from '@/pages/auth/LoginPage';
import { ProfilePage } from '@/pages/auth/ProfilePage';
import { RegisterPage } from '@/pages/auth/RegisterPage';
import { VerifyEmailPage } from '@/pages/auth/VerifyEmailPage';
import { HomeRedirect } from '@/pages/HomeRedirect';
import { NotFoundPage } from '@/pages/NotFoundPage';
import { TeammateModulePage } from '@/pages/TeammateModulePage';

/**
 * Root JobFit application defining AuthProvider, public auth views,
 * RBAC-protected portals for all 4 roles, and modular teammate route slots.
 */
export function App() {
  return (
    <AuthProvider>
      <Routes>
        {/* Public Auth Routes */}
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/verify-email" element={<VerifyEmailPage />} />

        {/* Main Responsive Application Shell */}
        <Route element={<AppLayout />}>
          <Route path="/" element={<HomeRedirect />} />

          {/* Public Job Board Placeholder (Giáp Đăng Khoa) */}
          <Route
            path="/jobs"
            element={
              <TeammateModulePage
                title="Public Job Board & Fulltext Search"
                ownerName="Giáp Đăng Khoa"
                ownerStudentId="ITCSIU24041"
                moduleScope="job/"
                plannedFeatures={[
                  'MySQL 8.0 FULLTEXT keyword search across job titles & descriptions with result highlighting',
                  '6-filter sidebar (work mode, job type, salary range, location, skill, experience) + saved searches',
                  'Configurable pagination (10/20/50/100) and job detail view with weighted MatchScore breakdown',
                ]}
              />
            }
          />

          {/* Authenticated Common Routes (All 4 Roles) */}
          <Route element={<ProtectedRoute />}>
            <Route path="/profile" element={<ProfilePage />} />
            <Route
              path="/notifications"
              element={
                <TeammateModulePage
                  title="Real-Time Notification Center (SSE)"
                  ownerName="Lê Tấn Thịnh"
                  ownerStudentId="ITCSIU22239"
                  moduleScope="notification/"
                  plannedFeatures={[
                    'Live Server-Sent Events stream (/api/v1/notifications/stream) with unread badge counters',
                    'Mark as read / unread actions and click-through navigation to applications & interviews',
                    'Fault-tolerant async SMTP email notifications for job approvals and interview reminders',
                  ]}
                />
              }
            />
          </Route>

          {/* Job Seeker Routes */}
          <Route element={<ProtectedRoute allowedRoles={['JOB_SEEKER']} />}>
            <Route
              path="/jobs/recommended"
              element={
                <TeammateModulePage
                  title="Recommended Jobs"
                  ownerName="Giáp Đăng Khoa"
                  ownerStudentId="ITCSIU24041"
                  moduleScope="job/"
                  plannedFeatures={[
                    'Top 10 unapplied OPEN jobs ranked by default resume skills & saved_jobs affinity',
                    'Transparent match explanations highlighting matchedSkills and missingRequiredSkills',
                  ]}
                />
              }
            />
            <Route
              path="/candidate/resumes"
              element={
                <TeammateModulePage
                  title="Resume Manager & PDF Skill Parser"
                  ownerName="Lê Tấn Thịnh"
                  ownerStudentId="ITCSIU22239"
                  moduleScope="resume/"
                  plannedFeatures={[
                    'Secure PDF CV upload (<= 5MB, .pdf extension, %PDF- magic byte verification)',
                    'Apache PDFBox auto-extraction matching skills against the database skills catalog',
                    'Inline PDF preview and default resume selection for one-click job applications',
                  ]}
                />
              }
            />
            <Route
              path="/candidate/applications"
              element={
                <TeammateModulePage
                  title="My Applications Timeline"
                  ownerName="Lê Tấn Thịnh"
                  ownerStudentId="ITCSIU22239"
                  moduleScope="application/"
                  plannedFeatures={[
                    'Application status timeline (SUBMITTED -> REVIEWING -> SHORTLISTED -> INTERVIEW_SCHEDULED -> OFFERED -> HIRED)',
                    'Match score snapshot display and candidate self-withdraw workflow',
                  ]}
                />
              }
            />
            <Route
              path="/candidate/interviews"
              element={
                <TeammateModulePage
                  title="My Scheduled Interviews"
                  ownerName="Lê Tấn Thịnh"
                  ownerStudentId="ITCSIU22239"
                  moduleScope="interview/"
                  plannedFeatures={[
                    'Upcoming interview schedule with meeting links / locations and 24-hour reminders',
                    'RFC 5545 .ics calendar file export for Google Calendar / Outlook',
                  ]}
                />
              }
            />
          </Route>

          {/* Employer Routes */}
          <Route element={<ProtectedRoute allowedRoles={['EMPLOYER']} />}>
            <Route
              path="/employer/company"
              element={
                <TeammateModulePage
                  title="Employer Company Profile"
                  ownerName="Giáp Đăng Khoa"
                  ownerStudentId="ITCSIU24041"
                  moduleScope="company/"
                  plannedFeatures={[
                    'Company profile CRUD with unique tax code validation and ownership enforcement (anti-IDOR)',
                    'Soft-delete guard blocking deletion while OPEN or PENDING job postings exist',
                  ]}
                />
              }
            />
            <Route
              path="/employer/jobs"
              element={
                <TeammateModulePage
                  title="Employer Job Postings"
                  ownerName="Giáp Đăng Khoa"
                  ownerStudentId="ITCSIU24041"
                  moduleScope="job/"
                  plannedFeatures={[
                    'Create, edit, submit for approval, and soft-delete DRAFT/OPEN job postings',
                    'Cross-field salary validation (salary_max >= salary_min) and required/preferred skill weights',
                  ]}
                />
              }
            />
            <Route
              path="/employer/pipeline"
              element={
                <TeammateModulePage
                  title="Applicant Pipeline & Interview Scheduler"
                  ownerName="Lê Tấn Thịnh"
                  ownerStudentId="ITCSIU22239"
                  moduleScope="application/ & interview/"
                  plannedFeatures={[
                    'Candidate ranking ordered by match_score DESC with strict ApplicationStateMachine transitions',
                    'Conflict-free interview scheduling detecting interviewer & seeker overlaps (HTTP 409)',
                  ]}
                />
              }
            />
          </Route>

          {/* Agency Staff Routes */}
          <Route element={<ProtectedRoute allowedRoles={['STAFF', 'ADMIN']} />}>
            <Route
              path="/staff/moderation"
              element={
                <TeammateModulePage
                  title="Staff Job & Company Moderation Queue"
                  ownerName="Giáp Đăng Khoa"
                  ownerStudentId="ITCSIU24041"
                  moduleScope="job/ & company/"
                  plannedFeatures={[
                    'Review PENDING job postings and company verifications with approve/reject notes',
                    'Automatic audit trail logging and SSE notifications to owning employers',
                  ]}
                />
              }
            />
          </Route>

          {/* Admin Routes (Phạm Gia Huy) */}
          <Route element={<ProtectedRoute allowedRoles={['ADMIN']} />}>
            <Route path="/admin/users" element={<AdminUsersPage />} />
            <Route path="/admin/audit-logs" element={<AuditLogsPage />} />
            <Route
              path="/admin/skills"
              element={
                <TeammateModulePage
                  title="Skills Catalog Administration"
                  ownerName="Giáp Đăng Khoa"
                  ownerStudentId="ITCSIU24041"
                  moduleScope="skill/"
                  plannedFeatures={[
                    'CRUD management for standardized technical & soft skills across 8 categories',
                    'Database state protection blocking deletion of skills referenced by OPEN jobs',
                  ]}
                />
              }
            />
          </Route>

          {/* Fallback 404 */}
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Routes>
    </AuthProvider>
  );
}

export default App;

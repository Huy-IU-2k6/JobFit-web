import { Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/AppLayout';
import { ProtectedRoute } from '@/components/ProtectedRoute';
import { AuthProvider } from '@/context/AuthContext';
import { NotificationProvider } from '@/context/NotificationContext';
import { AdminUsersPage } from '@/pages/admin/AdminUsersPage';
import { AuditLogsPage } from '@/pages/admin/AuditLogsPage';
import { LoginPage } from '@/pages/auth/LoginPage';
import { ProfilePage } from '@/pages/auth/ProfilePage';
import { RegisterPage } from '@/pages/auth/RegisterPage';
import { VerifyEmailPage } from '@/pages/auth/VerifyEmailPage';
import { MyApplicationsPage } from '@/pages/candidate/MyApplicationsPage';
import { MyInterviewsPage } from '@/pages/candidate/MyInterviewsPage';
import { ResumeManagerPage } from '@/pages/candidate/ResumeManagerPage';
import { ApplicantPipelinePage } from '@/pages/employer/ApplicantPipelinePage';
import { HomeRedirect } from '@/pages/HomeRedirect';
import { NotFoundPage } from '@/pages/NotFoundPage';
import { NotificationsPage } from '@/pages/notifications/NotificationsPage';
import { TeammateModulePage } from '@/pages/TeammateModulePage';

/**
 * Root JobFit application defining AuthProvider, public auth views,
 * RBAC-protected portals for all 4 roles, and modular teammate route slots.
 */
export function App() {
  return (
    <AuthProvider>
      <NotificationProvider>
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
              <Route path="/notifications" element={<NotificationsPage />} />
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
              <Route path="/candidate/resumes" element={<ResumeManagerPage />} />
              <Route path="/candidate/applications" element={<MyApplicationsPage />} />
              <Route path="/candidate/interviews" element={<MyInterviewsPage />} />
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
              <Route path="/employer/pipeline" element={<ApplicantPipelinePage />} />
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
      </NotificationProvider>
    </AuthProvider>
  );
}

export default App;

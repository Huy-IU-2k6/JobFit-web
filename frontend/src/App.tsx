import { Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/AppLayout';
import { ProtectedRoute } from '@/components/ProtectedRoute';
import { AuthProvider } from '@/context/AuthContext';
import { NotificationProvider } from '@/context/NotificationContext';
import { AdminUsersPage } from '@/pages/admin/AdminUsersPage';
import { AuditLogsPage } from '@/pages/admin/AuditLogsPage';
import { ForgotPasswordPage } from '@/pages/auth/ForgotPasswordPage';
import { LoginPage } from '@/pages/auth/LoginPage';
import { ProfilePage } from '@/pages/auth/ProfilePage';
import { RegisterPage } from '@/pages/auth/RegisterPage';
import { ResetPasswordPage } from '@/pages/auth/ResetPasswordPage';
import { VerifyEmailPage } from '@/pages/auth/VerifyEmailPage';
import { MyApplicationsPage } from '@/pages/candidate/MyApplicationsPage';
import { MyInterviewsPage } from '@/pages/candidate/MyInterviewsPage';
import { ResumeManagerPage } from '@/pages/candidate/ResumeManagerPage';
import { ApplicantPipelinePage } from '@/pages/employer/ApplicantPipelinePage';
import { HomeRedirect } from '@/pages/HomeRedirect';
import { JobBoardPage } from '@/pages/JobBoardPage';
import { JobDetailPage, RecommendedJobsPage } from '@/pages/JobDetailAndRecommended';
import {
  AdminSkillsPage,
  EmployerCompanyPage,
  EmployerJobsPage,
  StaffModerationPage,
} from '@/pages/ManagementPortals';
import { NotFoundPage } from '@/pages/NotFoundPage';
import { NotificationsPage } from '@/pages/notifications/NotificationsPage';

/**
 * Root JobFit application defining AuthProvider, public auth views,
 * public Job Board & detail routes, and RBAC-protected portals for all 4 roles.
 */
export function App() {
  return (
    <AuthProvider>
      <NotificationProvider>
        <Routes>
          {/* Public Auth Routes */}
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />
          <Route path="/reset-password" element={<ResetPasswordPage />} />
          <Route path="/verify-email" element={<VerifyEmailPage />} />

          {/* Main Responsive Application Shell */}
          <Route element={<AppLayout />}>
            <Route path="/" element={<HomeRedirect />} />

            {/* Public Job Board & Job Detail */}
            <Route path="/jobs" element={<JobBoardPage />} />
            <Route path="/jobs/:id" element={<JobDetailPage />} />

            {/* Authenticated Common Routes (All 4 Roles) */}
            <Route element={<ProtectedRoute />}>
              <Route path="/profile" element={<ProfilePage />} />
              <Route path="/notifications" element={<NotificationsPage />} />
            </Route>

            {/* Job Seeker Routes */}
            <Route element={<ProtectedRoute allowedRoles={['JOB_SEEKER']} />}>
              <Route path="/jobs/recommended" element={<RecommendedJobsPage />} />
              <Route path="/candidate/resumes" element={<ResumeManagerPage />} />
              <Route path="/candidate/applications" element={<MyApplicationsPage />} />
              <Route path="/candidate/interviews" element={<MyInterviewsPage />} />
            </Route>

            {/* Employer Routes */}
            <Route element={<ProtectedRoute allowedRoles={['EMPLOYER']} />}>
              <Route path="/employer/company" element={<EmployerCompanyPage />} />
              <Route path="/employer/jobs" element={<EmployerJobsPage />} />
              <Route path="/employer/pipeline" element={<ApplicantPipelinePage />} />
            </Route>

            {/* Agency Staff Routes */}
            <Route element={<ProtectedRoute allowedRoles={['STAFF', 'ADMIN']} />}>
              <Route path="/staff/moderation" element={<StaffModerationPage />} />
            </Route>

            {/* Admin Routes */}
            <Route element={<ProtectedRoute allowedRoles={['ADMIN']} />}>
              <Route path="/admin/users" element={<AdminUsersPage />} />
              <Route path="/admin/audit-logs" element={<AuditLogsPage />} />
              <Route path="/admin/skills" element={<AdminSkillsPage />} />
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

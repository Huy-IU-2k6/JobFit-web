import { ShieldOff } from 'lucide-react';
import { Link, Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '@/context/AuthContext';
import type { Role } from '@/types';
import { getDefaultRouteForRole, ROLE_LABELS } from '@/utils/formatters';
import { SkeletonLoader } from './SkeletonLoader';

interface ProtectedRouteProps {
  allowedRoles?: Role[];
}

/**
 * Route guard enforcing authentication and optional RBAC role membership.
 * Redirects unauthenticated visitors to /login (preserving intended URL) and renders
 * an accessible 403 recovery view for unauthorized roles.
 */
export function ProtectedRoute({ allowedRoles }: ProtectedRouteProps) {
  const { user, isAuthenticated, isInitializing } = useAuth();
  const location = useLocation();

  if (isInitializing) {
    return (
      <div className="mx-auto max-w-5xl px-4 py-10 sm:px-6">
        <SkeletonLoader variant="stats" />
        <div className="mt-6">
          <SkeletonLoader variant="table" rows={4} />
        </div>
      </div>
    );
  }

  if (!isAuthenticated || !user) {
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  if (allowedRoles && allowedRoles.length > 0 && !allowedRoles.includes(user.role)) {
    const homeRoute = getDefaultRouteForRole(user.role);
    return (
      <div className="mx-auto flex max-w-lg flex-col items-center justify-center px-4 py-16 text-center">
        <div className="flex h-14 w-14 items-center justify-center rounded-full bg-red-100 text-red-700">
          <ShieldOff className="h-7 w-7" aria-hidden="true" />
        </div>
        <h1 className="mt-4 text-2xl font-bold text-slate-900">Access Denied (403)</h1>
        <p className="mt-2 text-sm leading-relaxed text-slate-600">
          Your current role (<strong className="font-semibold text-slate-800">{ROLE_LABELS[user.role]}</strong>)
          does not have permission to view this page.
        </p>
        <div className="mt-6 flex flex-wrap justify-center gap-3">
          <Link to={homeRoute} className="btn-primary">
            Return to Your Portal
          </Link>
          <Link to="/profile" className="btn-secondary">
            View My Profile
          </Link>
        </div>
      </div>
    );
  }

  return <Outlet />;
}

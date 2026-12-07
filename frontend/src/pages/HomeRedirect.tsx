import { Navigate } from 'react-router-dom';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { useAuth } from '@/context/AuthContext';
import { getDefaultRouteForRole } from '@/utils/formatters';

/**
 * Redirects visitors from "/" to their role-specific landing portal (or public /jobs when logged out).
 */
export function HomeRedirect() {
  const { user, isAuthenticated, isInitializing } = useAuth();

  if (isInitializing) {
    return (
      <div className="mx-auto max-w-5xl px-4 py-10 sm:px-6">
        <SkeletonLoader variant="stats" />
      </div>
    );
  }

  if (isAuthenticated && user) {
    return <Navigate to={getDefaultRouteForRole(user.role)} replace />;
  }

  return <Navigate to="/jobs" replace />;
}

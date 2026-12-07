import { useEffect, useState } from 'react';
import { CheckCircle2, Loader2, XCircle } from 'lucide-react';
import { Link, useSearchParams } from 'react-router-dom';
import { authApi } from '@/api/authApi';
import { useAuth } from '@/context/AuthContext';
import { parseApiError } from '@/utils/errorUtils';

/**
 * Handles one-time email verification links (/verify-email?token=...).
 */
export function VerifyEmailPage() {
  const [searchParams] = useSearchParams();
  const { isAuthenticated, refreshProfile } = useAuth();
  const token = searchParams.get('token')?.trim() ?? '';

  const [status, setStatus] = useState<'loading' | 'success' | 'error'>(
    token ? 'loading' : 'error',
  );
  const [message, setMessage] = useState<string>(
    token ? 'Verifying your email address...' : 'Verification token is missing from the link.',
  );

  useEffect(() => {
    if (!token) return;
    let active = true;

    authApi
      .verifyEmail(token)
      .then(async (serverMessage) => {
        if (!active) return;
        setStatus('success');
        setMessage(serverMessage || 'Your email address has been verified.');
        if (isAuthenticated) {
          await refreshProfile();
        }
      })
      .catch((error) => {
        if (!active) return;
        const parsed = parseApiError(error, 'Verification token is invalid or expired.');
        setStatus('error');
        setMessage(parsed.message);
      });

    return () => {
      active = false;
    };
  }, [token, isAuthenticated, refreshProfile]);

  return (
    <div className="flex min-h-screen items-center justify-center bg-surface-muted px-4 py-12">
      <div className="card w-full max-w-md p-8 text-center">
        {status === 'loading' && (
          <>
            <Loader2 className="mx-auto h-10 w-10 animate-spin text-brand-700" aria-hidden="true" />
            <h1 className="mt-4 text-xl font-bold text-slate-900">Verifying Email</h1>
            <p className="mt-2 text-sm text-slate-600">{message}</p>
          </>
        )}

        {status === 'success' && (
          <>
            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-accent-100 text-accent-700">
              <CheckCircle2 className="h-7 w-7" aria-hidden="true" />
            </div>
            <h1 className="mt-4 text-xl font-bold text-slate-900">Email Verified</h1>
            <p className="mt-2 text-sm text-slate-600">{message}</p>
            <div className="mt-6">
              <Link to={isAuthenticated ? '/profile' : '/login'} className="btn-primary w-full">
                {isAuthenticated ? 'Go to My Profile' : 'Proceed to Sign In'}
              </Link>
            </div>
          </>
        )}

        {status === 'error' && (
          <>
            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-red-100 text-red-700">
              <XCircle className="h-7 w-7" aria-hidden="true" />
            </div>
            <h1 className="mt-4 text-xl font-bold text-slate-900">Verification Failed</h1>
            <p className="mt-2 text-sm text-slate-600">{message}</p>
            <div className="mt-6 flex flex-col gap-2 sm:flex-row sm:justify-center">
              <Link to="/login" className="btn-primary">
                Go to Sign In
              </Link>
              <Link to="/jobs" className="btn-secondary">
                Browse Jobs
              </Link>
            </div>
          </>
        )}
      </div>
    </div>
  );
}

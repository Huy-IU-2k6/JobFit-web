import { useEffect, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { Briefcase, Clock, Eye, EyeOff, KeyRound, Loader2, Lock, Mail } from 'lucide-react';
import { useForm } from 'react-hook-form';
import toast from 'react-hot-toast';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { z } from 'zod';
import { FormErrorSummary } from '@/components/FormErrorSummary';
import { GoogleSignInButton } from '@/components/GoogleSignInButton';
import { useAuth } from '@/context/AuthContext';
import { parseApiError } from '@/utils/errorUtils';
import { getDefaultRouteForRole } from '@/utils/formatters';

const loginSchema = z.object({
  email: z
    .string()
    .trim()
    .min(1, 'Email address is required.')
    .email('Please enter a valid email address.'),
  password: z.string().min(1, 'Password is required.'),
});

type LoginFormValues = z.infer<typeof loginSchema>;

interface LocationState {
  from?: { pathname?: string };
}

/**
 * Corporate login page featuring debounced Zod inline validation, form-value preservation
 * on error, double-submit prevention, and live HTTP 429 rate-limit countdown handling.
 */
export function LoginPage() {
  const { login, loginWithGoogle, isAuthenticated, user } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [showPassword, setShowPassword] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [showForgotPrompt, setShowForgotPrompt] = useState(false);
  const [rateLimitSeconds, setRateLimitSeconds] = useState<number>(0);

  const fromPath = (location.state as LocationState | null)?.from?.pathname;

  useEffect(() => {
    if (isAuthenticated && user) {
      navigate(fromPath || getDefaultRouteForRole(user.role), { replace: true });
    }
  }, [isAuthenticated, user, fromPath, navigate]);

  useEffect(() => {
    if (rateLimitSeconds <= 0) return;
    const timer = window.setInterval(() => {
      setRateLimitSeconds((prev) => (prev <= 1 ? 0 : prev - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [rateLimitSeconds]);

  const {
    register,
    handleSubmit,
    setError,
    watch,
    formState: { errors, isSubmitting, submitCount },
  } = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
    mode: 'onChange',
    reValidateMode: 'onChange',
    delayError: 300,
    defaultValues: { email: '', password: '' },
  });

  const watchedEmail = watch('email')?.trim() ?? '';
  const forgotPasswordPath = watchedEmail
    ? `/forgot-password?email=${encodeURIComponent(watchedEmail)}`
    : '/forgot-password';

  const onSubmit = async (values: LoginFormValues) => {
    if (rateLimitSeconds > 0) return;
    setServerError(null);
    setShowForgotPrompt(false);

    try {
      const authData = await login({
        email: values.email.trim(),
        password: values.password,
      });
      toast.success(`Welcome back, ${authData.user.fullName}!`);
      const target = fromPath || getDefaultRouteForRole(authData.user.role);
      navigate(target, { replace: true });
    } catch (error) {
      const parsed = parseApiError(error, 'Unable to sign in. Please check your credentials.');
      if (parsed.status === 429) {
        setRateLimitSeconds(parsed.retryAfterSeconds ?? 60);
      }
      if (parsed.status === 401 || parsed.errorCode === 'INVALID_CREDENTIALS') {
        setShowForgotPrompt(true);
      }
      if (parsed.fieldErrors.email) {
        setError('email', { message: parsed.fieldErrors.email });
      }
      if (parsed.fieldErrors.password) {
        setError('password', { message: parsed.fieldErrors.password });
      }
      setServerError(parsed.message);
    }
  };

  const handleGoogleCredential = async (idToken: string) => {
    setServerError(null);
    setShowForgotPrompt(false);
    try {
      const authData = await loginWithGoogle(idToken);
      toast.success(`Signed in with Google as ${authData.user.fullName}!`);
      const target = fromPath || getDefaultRouteForRole(authData.user.role);
      navigate(target, { replace: true });
    } catch (error) {
      const parsed = parseApiError(error, 'Google sign-in failed. Please try again.');
      setServerError(parsed.message);
    }
  };

  const summaryFieldErrors =
    submitCount > 0
      ? {
          email: errors.email?.message,
          password: errors.password?.message,
        }
      : undefined;

  return (
    <div className="flex min-h-screen flex-col justify-center bg-surface-muted px-4 py-10 sm:px-6">
      <div className="mx-auto w-full max-w-md">
        <div className="mb-6 flex flex-col items-center text-center">
          <Link
            to="/"
            className="flex h-12 w-12 items-center justify-center rounded-xl bg-brand-700 text-white shadow-card"
            aria-label="JobFit Home"
          >
            <Briefcase className="h-6 w-6" aria-hidden="true" />
          </Link>
          <h1 className="mt-4 text-2xl font-bold tracking-tight text-slate-900">
            Sign in to JobFit
          </h1>
          <p className="mt-1.5 text-sm text-slate-600">
            Access your recruitment, candidate, or administration portal
          </p>
        </div>

        <div className="card p-6 sm:p-8">
          <form onSubmit={handleSubmit(onSubmit)} noValidate className="space-y-5">
            {rateLimitSeconds > 0 && (
              <div
                role="alert"
                className="flex items-start gap-2.5 rounded-lg border border-amber-300 bg-amber-50 p-3.5 text-sm text-amber-900"
              >
                <Clock className="mt-0.5 h-5 w-5 shrink-0 text-amber-700" aria-hidden="true" />
                <div>
                  <p className="font-semibold">Login temporarily rate-limited (HTTP 429)</p>
                  <p className="mt-0.5 text-amber-800">
                    Too many failed attempts from this network. Try again in{' '}
                    <strong>{rateLimitSeconds}s</strong>.
                  </p>
                </div>
              </div>
            )}

            <FormErrorSummary
              serverError={rateLimitSeconds > 0 ? null : serverError}
              fieldErrors={summaryFieldErrors}
            />

            <div>
              <label htmlFor="login-email" className="label-field">
                Email Address
              </label>
              <div className="relative">
                <Mail
                  className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                  aria-hidden="true"
                />
                <input
                  id="login-email"
                  type="email"
                  autoComplete="email"
                  placeholder="name@company.vn"
                  aria-invalid={Boolean(errors.email)}
                  aria-describedby={errors.email ? 'login-email-error' : undefined}
                  {...register('email')}
                  className={`input-field pl-10 ${errors.email ? 'input-field-error' : ''}`}
                />
              </div>
              {errors.email && (
                <p id="login-email-error" className="mt-1.5 text-xs font-medium text-red-700">
                  {errors.email.message}
                </p>
              )}
            </div>

            <div>
              <div className="mb-1 flex items-center justify-between gap-2">
                <label htmlFor="login-password" className="label-field mb-0">
                  Password
                </label>
                <Link
                  to={forgotPasswordPath}
                  className="text-xs font-semibold text-brand-700 hover:text-brand-800 hover:underline"
                >
                  Forgot password?
                </Link>
              </div>
              <div className="relative">
                <Lock
                  className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                  aria-hidden="true"
                />
                <input
                  id="login-password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  placeholder="Enter your password"
                  aria-invalid={Boolean(errors.password)}
                  aria-describedby={errors.password ? 'login-password-error' : undefined}
                  {...register('password')}
                  className={`input-field pl-10 pr-11 ${errors.password ? 'input-field-error' : ''}`}
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((prev) => !prev)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded-md p-1.5 text-slate-500 hover:bg-slate-100 hover:text-slate-700 focus:outline-none focus:ring-2 focus:ring-brand-500"
                >
                  {showPassword ? (
                    <EyeOff className="h-4 w-4" aria-hidden="true" />
                  ) : (
                    <Eye className="h-4 w-4" aria-hidden="true" />
                  )}
                </button>
              </div>
              {errors.password && (
                <p id="login-password-error" className="mt-1.5 text-xs font-medium text-red-700">
                  {errors.password.message}
                </p>
              )}
              {showForgotPrompt && (
                <div className="mt-2.5 flex items-center justify-between gap-2 rounded-lg border border-brand-200 bg-brand-50/70 px-3 py-2 text-xs text-brand-900">
                  <span>Wrong password? You can reset it via email.</span>
                  <Link
                    to={forgotPasswordPath}
                    className="inline-flex shrink-0 items-center gap-1 font-bold text-brand-700 hover:text-brand-900 hover:underline"
                  >
                    <KeyRound className="h-3.5 w-3.5" aria-hidden="true" />
                    Forgot password?
                  </Link>
                </div>
              )}
            </div>

            <button
              type="submit"
              disabled={isSubmitting || rateLimitSeconds > 0}
              className="btn-primary w-full py-2.5"
            >
              {isSubmitting && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
              <span>
                {isSubmitting
                  ? 'Signing in...'
                  : rateLimitSeconds > 0
                    ? `Locked (${rateLimitSeconds}s)`
                    : 'Sign In'}
              </span>
            </button>
          </form>

          <div className="relative my-5">
            <div className="absolute inset-0 flex items-center" aria-hidden="true">
              <div className="w-full border-t border-surface-border" />
            </div>
            <div className="relative flex justify-center text-xs uppercase tracking-wide">
              <span className="bg-white px-3 font-medium text-slate-500">Or continue with</span>
            </div>
          </div>

          <GoogleSignInButton
            onCredential={handleGoogleCredential}
            disabled={isSubmitting || rateLimitSeconds > 0}
          />

          <div className="mt-6 border-t border-surface-border pt-5 text-center text-sm text-slate-600">
            New to JobFit?{' '}
            <Link
              to="/register"
              className="font-semibold text-brand-700 hover:text-brand-800 hover:underline"
            >
              Create an account
            </Link>
          </div>
        </div>

        <p className="mt-5 text-center text-xs text-slate-500">
          Protected with BCrypt hashing, stateless JWT tokens, and brute-force rate limiting.
        </p>
      </div>
    </div>
  );
}

import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { Briefcase, CheckCircle2, Eye, EyeOff, KeyRound, Loader2, Lock, XCircle } from 'lucide-react';
import { useForm } from 'react-hook-form';
import toast from 'react-hot-toast';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { z } from 'zod';
import { authApi } from '@/api/authApi';
import { FormErrorSummary } from '@/components/FormErrorSummary';
import { parseApiError } from '@/utils/errorUtils';
import { evaluatePasswordStrength } from '@/utils/formatters';

const STRONG_PASSWORD_REGEX = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z\d]).{8,72}$/;

const resetSchema = z
  .object({
    newPassword: z
      .string()
      .regex(
        STRONG_PASSWORD_REGEX,
        'Password must be 8–72 characters with uppercase, lowercase, number, and special character.',
      ),
    confirmPassword: z.string().min(1, 'Please confirm your new password.'),
  })
  .refine((data) => data.newPassword === data.confirmPassword, {
    path: ['confirmPassword'],
    message: 'Passwords do not match.',
  });

type ResetFormValues = z.infer<typeof resetSchema>;

/**
 * Completes a single-use password reset from emailed link (/reset-password?token=...).
 */
export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const token = searchParams.get('token')?.trim() ?? '';

  const [showPassword, setShowPassword] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  const {
    register,
    handleSubmit,
    watch,
    formState: { errors, isSubmitting, submitCount },
  } = useForm<ResetFormValues>({
    resolver: zodResolver(resetSchema),
    mode: 'onChange',
    delayError: 300,
    defaultValues: { newPassword: '', confirmPassword: '' },
  });

  const watchedPassword = watch('newPassword');
  const strength = evaluatePasswordStrength(watchedPassword || '');

  const onSubmit = async (values: ResetFormValues) => {
    setServerError(null);
    try {
      const msg = await authApi.resetPassword(token, values.newPassword);
      setDone(true);
      toast.success(msg || 'Password reset successfully!');
      window.setTimeout(() => navigate('/login', { replace: true }), 1800);
    } catch (error) {
      const parsed = parseApiError(error, 'Reset link is invalid or expired. Please request a new one.');
      setServerError(parsed.message);
    }
  };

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
            Set a new password
          </h1>
          <p className="mt-1.5 text-sm text-slate-600">
            Choose a strong password for your JobFit account.
          </p>
        </div>

        <div className="card p-6 sm:p-8">
          {!token ? (
            <div className="space-y-4 text-center">
              <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-red-50 text-red-700">
                <XCircle className="h-7 w-7" aria-hidden="true" />
              </div>
              <h2 className="text-lg font-bold text-slate-900">Invalid reset link</h2>
              <p className="text-sm text-slate-600">
                The password reset token is missing from this URL. Please request a new reset link.
              </p>
              <Link to="/forgot-password" className="btn-primary w-full justify-center">
                Request New Reset Link
              </Link>
            </div>
          ) : done ? (
            <div className="space-y-4 text-center">
              <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-accent-50 text-accent-700">
                <CheckCircle2 className="h-7 w-7" aria-hidden="true" />
              </div>
              <h2 className="text-lg font-bold text-slate-900">Password Updated</h2>
              <p className="text-sm text-slate-600">
                Your password has been reset. Redirecting you to Sign In...
              </p>
              <Link to="/login" className="btn-primary w-full justify-center">
                Go to Sign In
              </Link>
            </div>
          ) : (
            <form onSubmit={handleSubmit(onSubmit)} noValidate className="space-y-5">
              <FormErrorSummary
                serverError={serverError}
                fieldErrors={
                  submitCount > 0
                    ? {
                        newPassword: errors.newPassword?.message,
                        confirmPassword: errors.confirmPassword?.message,
                      }
                    : undefined
                }
              />

              <div>
                <label htmlFor="reset-new-password" className="label-field">
                  New Password
                </label>
                <div className="relative">
                  <Lock
                    className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                    aria-hidden="true"
                  />
                  <input
                    id="reset-new-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                    placeholder="At least 8 characters"
                    aria-invalid={Boolean(errors.newPassword)}
                    {...register('newPassword')}
                    className={`input-field pl-10 pr-11 ${errors.newPassword ? 'input-field-error' : ''}`}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((prev) => !prev)}
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded-md p-1.5 text-slate-500 hover:bg-slate-100 hover:text-slate-700"
                  >
                    {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </button>
                </div>
                {watchedPassword && (
                  <div className="mt-2 flex items-center gap-2">
                    <div className="grid flex-1 grid-cols-4 gap-1">
                      {[1, 2, 3, 4].map((segment) => (
                        <div
                          key={segment}
                          className={`h-1.5 rounded-full ${
                            strength.score >= segment ? strength.barColor : 'bg-slate-200'
                          }`}
                        />
                      ))}
                    </div>
                    <span className="text-xs font-semibold text-slate-700">{strength.label}</span>
                  </div>
                )}
                {errors.newPassword && (
                  <p className="mt-1.5 text-xs font-medium text-red-700">
                    {errors.newPassword.message}
                  </p>
                )}
              </div>

              <div>
                <label htmlFor="reset-confirm-password" className="label-field">
                  Confirm New Password
                </label>
                <div className="relative">
                  <Lock
                    className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                    aria-hidden="true"
                  />
                  <input
                    id="reset-confirm-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                    placeholder="Re-enter your new password"
                    aria-invalid={Boolean(errors.confirmPassword)}
                    {...register('confirmPassword')}
                    className={`input-field pl-10 ${errors.confirmPassword ? 'input-field-error' : ''}`}
                  />
                </div>
                {errors.confirmPassword && (
                  <p className="mt-1.5 text-xs font-medium text-red-700">
                    {errors.confirmPassword.message}
                  </p>
                )}
              </div>

              <button
                type="submit"
                disabled={isSubmitting}
                className="btn-accent w-full justify-center py-2.5"
              >
                {isSubmitting ? (
                  <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                ) : (
                  <KeyRound className="h-4 w-4" aria-hidden="true" />
                )}
                <span>{isSubmitting ? 'Resetting Password...' : 'Reset Password'}</span>
              </button>
            </form>
          )}
        </div>
      </div>
    </div>
  );
}

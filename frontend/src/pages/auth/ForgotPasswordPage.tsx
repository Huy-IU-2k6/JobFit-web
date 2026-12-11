import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { ArrowLeft, Briefcase, CheckCircle2, Loader2, Mail } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { Link, useSearchParams } from 'react-router-dom';
import { z } from 'zod';
import { authApi } from '@/api/authApi';
import { FormErrorSummary } from '@/components/FormErrorSummary';
import { parseApiError } from '@/utils/errorUtils';

const forgotSchema = z.object({
  email: z
    .string()
    .trim()
    .min(1, 'Email address is required.')
    .email('Please enter a valid email address.'),
});

type ForgotFormValues = z.infer<typeof forgotSchema>;

/**
 * Self-service Forgot Password request page (/forgot-password).
 */
export function ForgotPasswordPage() {
  const [searchParams] = useSearchParams();
  const initialEmail = searchParams.get('email')?.trim() ?? '';
  const [serverError, setServerError] = useState<string | null>(null);
  const [submittedEmail, setSubmittedEmail] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting, submitCount },
  } = useForm<ForgotFormValues>({
    resolver: zodResolver(forgotSchema),
    mode: 'onChange',
    delayError: 300,
    defaultValues: { email: initialEmail },
  });

  const onSubmit = async (values: ForgotFormValues) => {
    setServerError(null);
    try {
      await authApi.forgotPassword(values.email.trim());
      setSubmittedEmail(values.email.trim());
    } catch (error) {
      const parsed = parseApiError(error, 'Unable to send password reset email. Please try again.');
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
            Forgot your password?
          </h1>
          <p className="mt-1.5 text-sm text-slate-600">
            Enter your account email and we will send you a 30-minute reset link.
          </p>
        </div>

        <div className="card p-6 sm:p-8">
          {submittedEmail ? (
            <div className="space-y-4 text-center">
              <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-accent-50 text-accent-700">
                <CheckCircle2 className="h-7 w-7" aria-hidden="true" />
              </div>
              <h2 className="text-lg font-bold text-slate-900">Check your inbox</h2>
              <p className="text-sm leading-relaxed text-slate-600">
                If an account exists for <strong>{submittedEmail}</strong>, we have sent a password
                reset link valid for 30 minutes. Please also check your Spam folder.
              </p>
              <div className="flex flex-col gap-2 pt-2">
                <Link to="/login" className="btn-primary w-full justify-center">
                  Back to Sign In
                </Link>
                <button
                  type="button"
                  onClick={() => setSubmittedEmail(null)}
                  className="btn-secondary w-full justify-center text-xs"
                >
                  Try another email address
                </button>
              </div>
            </div>
          ) : (
            <form onSubmit={handleSubmit(onSubmit)} noValidate className="space-y-5">
              <FormErrorSummary
                serverError={serverError}
                fieldErrors={submitCount > 0 ? { email: errors.email?.message } : undefined}
              />

              <div>
                <label htmlFor="forgot-email" className="label-field">
                  Email Address
                </label>
                <div className="relative">
                  <Mail
                    className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                    aria-hidden="true"
                  />
                  <input
                    id="forgot-email"
                    type="email"
                    autoComplete="email"
                    placeholder="name@company.vn"
                    aria-invalid={Boolean(errors.email)}
                    aria-describedby={errors.email ? 'forgot-email-error' : undefined}
                    {...register('email')}
                    className={`input-field pl-10 ${errors.email ? 'input-field-error' : ''}`}
                  />
                </div>
                {errors.email && (
                  <p id="forgot-email-error" className="mt-1.5 text-xs font-medium text-red-700">
                    {errors.email.message}
                  </p>
                )}
              </div>

              <button
                type="submit"
                disabled={isSubmitting}
                className="btn-primary w-full py-2.5"
              >
                {isSubmitting && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
                <span>{isSubmitting ? 'Sending Reset Link...' : 'Send Reset Link'}</span>
              </button>

              <div className="border-t border-surface-border pt-4 text-center">
                <Link
                  to="/login"
                  className="inline-flex items-center gap-1.5 text-sm font-semibold text-brand-700 hover:text-brand-800 hover:underline"
                >
                  <ArrowLeft className="h-4 w-4" aria-hidden="true" />
                  Back to Sign In
                </Link>
              </div>
            </form>
          )}
        </div>
      </div>
    </div>
  );
}

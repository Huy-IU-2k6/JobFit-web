import { useEffect, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import {
  ArrowLeft,
  ArrowRight,
  Briefcase,
  Building2,
  Check,
  CheckCircle2,
  Eye,
  EyeOff,
  Loader2,
  UserSearch,
} from 'lucide-react';
import { useForm } from 'react-hook-form';
import toast from 'react-hot-toast';
import { Link, useNavigate } from 'react-router-dom';
import { z } from 'zod';
import { FormErrorSummary } from '@/components/FormErrorSummary';
import { useAuth } from '@/context/AuthContext';
import { parseApiError } from '@/utils/errorUtils';
import { evaluatePasswordStrength, getDefaultRouteForRole } from '@/utils/formatters';

const STRONG_PASSWORD_REGEX = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z\d]).{8,72}$/;
const PHONE_REGEX = /^(\+?[0-9\s\-()]{8,20})?$/;

const registerSchema = z
  .object({
    role: z.enum(['JOB_SEEKER', 'EMPLOYER'], {
      required_error: 'Please select an account type.',
    }),
    email: z
      .string()
      .trim()
      .min(1, 'Email address is required.')
      .email('Please enter a valid email address.')
      .max(255, 'Email address must not exceed 255 characters.'),
    fullName: z
      .string()
      .trim()
      .min(2, 'Full name must be at least 2 characters.')
      .max(150, 'Full name must not exceed 150 characters.'),
    phone: z
      .string()
      .trim()
      .regex(PHONE_REGEX, 'Phone must be 8–20 characters (digits, +, spaces, -, or parentheses).')
      .optional()
      .or(z.literal('')),
    password: z
      .string()
      .regex(
        STRONG_PASSWORD_REGEX,
        'Password must be 8–72 characters with uppercase, lowercase, number, and special character.',
      ),
    confirmPassword: z.string().min(1, 'Please confirm your password.'),
  })
  .refine((data) => data.password === data.confirmPassword, {
    path: ['confirmPassword'],
    message: 'Passwords do not match.',
  });

type RegisterFormValues = z.infer<typeof registerSchema>;

/**
 * Multi-step user registration wizard:
 * Step 1: Role selection (JOB_SEEKER / EMPLOYER) & Email validation
 * Step 2: Profile details & strong password checklist with debounced inline feedback
 */
export function RegisterPage() {
  const { register: registerAccount, isAuthenticated, user } = useAuth();
  const navigate = useNavigate();
  const [step, setStep] = useState<1 | 2>(1);
  const [showPassword, setShowPassword] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);

  useEffect(() => {
    if (isAuthenticated && user) {
      navigate(getDefaultRouteForRole(user.role), { replace: true });
    }
  }, [isAuthenticated, user, navigate]);

  const {
    register,
    handleSubmit,
    trigger,
    watch,
    setValue,
    setError,
    formState: { errors, isSubmitting, submitCount },
  } = useForm<RegisterFormValues>({
    resolver: zodResolver(registerSchema),
    mode: 'onChange',
    reValidateMode: 'onChange',
    delayError: 300,
    defaultValues: {
      role: 'JOB_SEEKER',
      email: '',
      fullName: '',
      phone: '',
      password: '',
      confirmPassword: '',
    },
  });

  const selectedRole = watch('role');
  const passwordValue = watch('password');
  const strength = evaluatePasswordStrength(passwordValue || '');

  const handleNextStep = async () => {
    setServerError(null);
    const stepOneValid = await trigger(['role', 'email']);
    if (stepOneValid) {
      setStep(2);
    }
  };

  const onSubmit = async (values: RegisterFormValues) => {
    setServerError(null);
    try {
      const authData = await registerAccount({
        email: values.email.trim(),
        password: values.password,
        fullName: values.fullName.trim(),
        phone: values.phone?.trim() || undefined,
        role: values.role,
      });

      toast.success('Account created! Check your inbox to verify your email.');
      navigate(getDefaultRouteForRole(authData.user?.role ?? values.role), { replace: true });
    } catch (error) {
      const parsed = parseApiError(error, 'Registration failed. Please review your details.');
      setServerError(parsed.message);

      // Map backend fieldErrors back onto form inputs while preserving all entered user values.
      let navigateBackToStepOne = false;
      Object.entries(parsed.fieldErrors).forEach(([field, message]) => {
        if (field === 'email' || field === 'role') {
          navigateBackToStepOne = true;
        }
        if (field in values) {
          setError(field as keyof RegisterFormValues, { message });
        }
      });

      if (parsed.errorCode === 'DUPLICATE_EMAIL') {
        setError('email', { message: parsed.message });
        navigateBackToStepOne = true;
      }

      if (navigateBackToStepOne) {
        setStep(1);
      }
    }
  };

  const summaryFieldErrors =
    submitCount > 0
      ? {
          role: errors.role?.message,
          email: errors.email?.message,
          fullName: errors.fullName?.message,
          phone: errors.phone?.message,
          password: errors.password?.message,
          confirmPassword: errors.confirmPassword?.message,
        }
      : undefined;

  return (
    <div className="flex min-h-screen flex-col justify-center bg-surface-muted px-4 py-10 sm:px-6">
      <div className="mx-auto w-full max-w-lg">
        <div className="mb-6 flex flex-col items-center text-center">
          <Link
            to="/"
            className="flex h-12 w-12 items-center justify-center rounded-xl bg-brand-700 text-white shadow-card"
            aria-label="JobFit Home"
          >
            <Briefcase className="h-6 w-6" aria-hidden="true" />
          </Link>
          <h1 className="mt-4 text-2xl font-bold tracking-tight text-slate-900">
            Create your JobFit account
          </h1>
          <p className="mt-1.5 text-sm text-slate-600">
            Complete two quick steps to join the employment agency platform
          </p>
        </div>

        {/* Multi-step Progress Indicator */}
        <ol
          aria-label="Registration steps"
          className="mb-5 grid grid-cols-2 gap-3 rounded-xl border border-surface-border bg-white p-3 shadow-card"
        >
          <li
            className={`flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-semibold ${
              step === 1
                ? 'bg-brand-50 text-brand-800'
                : 'bg-accent-50 text-accent-800'
            }`}
          >
            <span
              className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-full text-xs font-bold ${
                step === 1 ? 'bg-brand-700 text-white' : 'bg-accent-600 text-white'
              }`}
            >
              {step > 1 ? <Check className="h-3.5 w-3.5" aria-hidden="true" /> : '1'}
            </span>
            <span>Account &amp; Role</span>
          </li>
          <li
            className={`flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-semibold ${
              step === 2 ? 'bg-brand-50 text-brand-800' : 'text-slate-500'
            }`}
          >
            <span
              className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-full text-xs font-bold ${
                step === 2
                  ? 'bg-brand-700 text-white'
                  : 'border border-slate-300 bg-white text-slate-500'
              }`}
            >
              2
            </span>
            <span>Profile &amp; Password</span>
          </li>
        </ol>

        <div className="card p-6 sm:p-8">
          <form onSubmit={handleSubmit(onSubmit)} noValidate className="space-y-5">
            <FormErrorSummary serverError={serverError} fieldErrors={summaryFieldErrors} />

            {step === 1 ? (
              <div className="space-y-5">
                <fieldset>
                  <legend className="label-field">Choose Account Type</legend>
                  <div className="mt-1 grid grid-cols-1 gap-3 sm:grid-cols-2">
                    <button
                      type="button"
                      onClick={() => setValue('role', 'JOB_SEEKER', { shouldValidate: true })}
                      aria-pressed={selectedRole === 'JOB_SEEKER'}
                      className={`flex flex-col items-start rounded-xl border-2 p-4 text-left transition-all focus:outline-none focus:ring-2 focus:ring-brand-500 ${
                        selectedRole === 'JOB_SEEKER'
                          ? 'border-brand-700 bg-brand-50/70'
                          : 'border-slate-200 bg-white hover:border-slate-300'
                      }`}
                    >
                      <div className="flex w-full items-center justify-between">
                        <UserSearch className="h-5 w-5 text-brand-700" aria-hidden="true" />
                        {selectedRole === 'JOB_SEEKER' && (
                          <CheckCircle2 className="h-5 w-5 text-accent-600" aria-hidden="true" />
                        )}
                      </div>
                      <span className="mt-2.5 text-sm font-bold text-slate-900">Job Seeker</span>
                      <span className="mt-1 text-xs text-slate-600">
                        Upload resumes, track applications, and discover matched jobs.
                      </span>
                    </button>

                    <button
                      type="button"
                      onClick={() => setValue('role', 'EMPLOYER', { shouldValidate: true })}
                      aria-pressed={selectedRole === 'EMPLOYER'}
                      className={`flex flex-col items-start rounded-xl border-2 p-4 text-left transition-all focus:outline-none focus:ring-2 focus:ring-brand-500 ${
                        selectedRole === 'EMPLOYER'
                          ? 'border-brand-700 bg-brand-50/70'
                          : 'border-slate-200 bg-white hover:border-slate-300'
                      }`}
                    >
                      <div className="flex w-full items-center justify-between">
                        <Building2 className="h-5 w-5 text-brand-700" aria-hidden="true" />
                        {selectedRole === 'EMPLOYER' && (
                          <CheckCircle2 className="h-5 w-5 text-accent-600" aria-hidden="true" />
                        )}
                      </div>
                      <span className="mt-2.5 text-sm font-bold text-slate-900">Employer</span>
                      <span className="mt-1 text-xs text-slate-600">
                        Publish job postings, review candidates, and schedule interviews.
                      </span>
                    </button>
                  </div>
                </fieldset>

                <div>
                  <label htmlFor="register-email" className="label-field">
                    Work or Personal Email
                  </label>
                  <input
                    id="register-email"
                    type="email"
                    autoComplete="email"
                    placeholder="you@example.vn"
                    aria-invalid={Boolean(errors.email)}
                    aria-describedby={errors.email ? 'register-email-error' : undefined}
                    {...register('email')}
                    className={`input-field ${errors.email ? 'input-field-error' : ''}`}
                  />
                  {errors.email && (
                    <p id="register-email-error" className="mt-1.5 text-xs font-medium text-red-700">
                      {errors.email.message}
                    </p>
                  )}
                </div>

                <button type="button" onClick={handleNextStep} className="btn-primary w-full py-2.5">
                  <span>Continue to Profile &amp; Security</span>
                  <ArrowRight className="h-4 w-4" aria-hidden="true" />
                </button>
              </div>
            ) : (
              <div className="space-y-4">
                <div>
                  <label htmlFor="register-full-name" className="label-field">
                    Full Name
                  </label>
                  <input
                    id="register-full-name"
                    type="text"
                    autoComplete="name"
                    placeholder="Nguyen Minh Anh"
                    aria-invalid={Boolean(errors.fullName)}
                    aria-describedby={errors.fullName ? 'register-fullname-error' : undefined}
                    {...register('fullName')}
                    className={`input-field ${errors.fullName ? 'input-field-error' : ''}`}
                  />
                  {errors.fullName && (
                    <p id="register-fullname-error" className="mt-1.5 text-xs font-medium text-red-700">
                      {errors.fullName.message}
                    </p>
                  )}
                </div>

                <div>
                  <label htmlFor="register-phone" className="label-field">
                    Phone Number <span className="font-normal text-slate-500">(optional)</span>
                  </label>
                  <input
                    id="register-phone"
                    type="tel"
                    autoComplete="tel"
                    placeholder="+84901234567"
                    aria-invalid={Boolean(errors.phone)}
                    aria-describedby={errors.phone ? 'register-phone-error' : undefined}
                    {...register('phone')}
                    className={`input-field ${errors.phone ? 'input-field-error' : ''}`}
                  />
                  {errors.phone && (
                    <p id="register-phone-error" className="mt-1.5 text-xs font-medium text-red-700">
                      {errors.phone.message}
                    </p>
                  )}
                </div>

                <div>
                  <label htmlFor="register-password" className="label-field">
                    Password
                  </label>
                  <div className="relative">
                    <input
                      id="register-password"
                      type={showPassword ? 'text' : 'password'}
                      autoComplete="new-password"
                      placeholder="Create a strong password"
                      aria-invalid={Boolean(errors.password)}
                      aria-describedby="register-password-rules"
                      {...register('password')}
                      className={`input-field pr-11 ${errors.password ? 'input-field-error' : ''}`}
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

                  {/* Password Strength Meter */}
                  <div id="register-password-rules" className="mt-2.5 space-y-2">
                    <div className="flex items-center justify-between text-xs">
                      <span className="text-slate-600">Password strength</span>
                      <span className="font-semibold text-slate-800">
                        {passwordValue ? strength.label : 'Not entered'}
                      </span>
                    </div>
                    <div className="grid grid-cols-4 gap-1.5">
                      {[1, 2, 3, 4].map((segment) => (
                        <div
                          key={segment}
                          className={`h-1.5 rounded-full transition-colors ${
                            passwordValue && strength.score >= segment
                              ? strength.barColor
                              : 'bg-slate-200'
                          }`}
                        />
                      ))}
                    </div>
                    <ul className="grid grid-cols-1 gap-1 text-xs text-slate-600 sm:grid-cols-2">
                      <li className={strength.checks.length ? 'font-medium text-accent-700' : ''}>
                        {strength.checks.length ? '✓' : '•'} 8–72 characters
                      </li>
                      <li className={strength.checks.upperAndLower ? 'font-medium text-accent-700' : ''}>
                        {strength.checks.upperAndLower ? '✓' : '•'} Uppercase &amp; lowercase
                      </li>
                      <li className={strength.checks.number ? 'font-medium text-accent-700' : ''}>
                        {strength.checks.number ? '✓' : '•'} At least one number
                      </li>
                      <li className={strength.checks.special ? 'font-medium text-accent-700' : ''}>
                        {strength.checks.special ? '✓' : '•'} Special character (!@#$%)
                      </li>
                    </ul>
                  </div>

                  {errors.password && (
                    <p className="mt-1.5 text-xs font-medium text-red-700">
                      {errors.password.message}
                    </p>
                  )}
                </div>

                <div>
                  <label htmlFor="register-confirm-password" className="label-field">
                    Confirm Password
                  </label>
                  <input
                    id="register-confirm-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                    placeholder="Re-enter your password"
                    aria-invalid={Boolean(errors.confirmPassword)}
                    aria-describedby={errors.confirmPassword ? 'register-confirm-error' : undefined}
                    {...register('confirmPassword')}
                    className={`input-field ${errors.confirmPassword ? 'input-field-error' : ''}`}
                  />
                  {errors.confirmPassword && (
                    <p id="register-confirm-error" className="mt-1.5 text-xs font-medium text-red-700">
                      {errors.confirmPassword.message}
                    </p>
                  )}
                </div>

                <div className="flex flex-col-reverse gap-2.5 pt-1 sm:flex-row">
                  <button
                    type="button"
                    onClick={() => setStep(1)}
                    disabled={isSubmitting}
                    className="btn-secondary sm:w-auto"
                  >
                    <ArrowLeft className="h-4 w-4" aria-hidden="true" />
                    Back
                  </button>
                  <button
                    type="submit"
                    disabled={isSubmitting}
                    className="btn-accent flex-1 py-2.5"
                  >
                    {isSubmitting && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
                    <span>{isSubmitting ? 'Creating Account...' : 'Complete Registration'}</span>
                  </button>
                </div>
              </div>
            )}
          </form>

          <div className="mt-6 border-t border-surface-border pt-5 text-center text-sm text-slate-600">
            Already have an account?{' '}
            <Link
              to="/login"
              className="font-semibold text-brand-700 hover:text-brand-800 hover:underline"
            >
              Sign in
            </Link>
          </div>
        </div>
      </div>
    </div>
  );
}

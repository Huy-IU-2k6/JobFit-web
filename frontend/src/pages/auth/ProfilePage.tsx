import { useEffect, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import {
  BadgeCheck,
  Calendar,
  KeyRound,
  Loader2,
  Mail,
  Save,
  Send,
  ShieldAlert,
  UserCircle,
} from 'lucide-react';
import { useForm } from 'react-hook-form';
import toast from 'react-hot-toast';
import { z } from 'zod';
import { authApi } from '@/api/authApi';
import { FormErrorSummary } from '@/components/FormErrorSummary';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { useAuth } from '@/context/AuthContext';
import { parseApiError } from '@/utils/errorUtils';
import {
  evaluatePasswordStrength,
  formatDate,
  ROLE_BADGE_CLASSES,
  ROLE_LABELS,
} from '@/utils/formatters';

const PHONE_REGEX = /^(\+?[0-9\s\-()]{8,20})?$/;
const STRONG_PASSWORD_REGEX = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z\d]).{8,72}$/;

const profileSchema = z.object({
  fullName: z
    .string()
    .trim()
    .min(2, 'Full name must be at least 2 characters.')
    .max(150, 'Full name must not exceed 150 characters.'),
  phone: z
    .string()
    .trim()
    .regex(PHONE_REGEX, 'Phone must be 8–20 characters containing digits, +, spaces, -, or parentheses.')
    .optional()
    .or(z.literal('')),
});

const passwordSchema = z
  .object({
    currentPassword: z.string().min(1, 'Current password is required.'),
    newPassword: z
      .string()
      .regex(
        STRONG_PASSWORD_REGEX,
        'New password must be 8–72 characters with uppercase, lowercase, number, and special character.',
      ),
    confirmNewPassword: z.string().min(1, 'Please confirm your new password.'),
  })
  .refine((data) => data.newPassword === data.confirmNewPassword, {
    path: ['confirmNewPassword'],
    message: 'New passwords do not match.',
  })
  .refine((data) => data.currentPassword !== data.newPassword, {
    path: ['newPassword'],
    message: 'New password must be different from your current password.',
  });

type ProfileFormValues = z.infer<typeof profileSchema>;
type PasswordFormValues = z.infer<typeof passwordSchema>;

/**
 * Self-service account management page allowing users across all 4 RBAC roles
 * to view account metadata, update profile details, and securely rotate passwords.
 */
export function ProfilePage() {
  const { user, updateCurrentUser } = useAuth();
  const [profileServerError, setProfileServerError] = useState<string | null>(null);
  const [passwordServerError, setPasswordServerError] = useState<string | null>(null);
  const [sendingVerification, setSendingVerification] = useState(false);
  const [verificationCooldown, setVerificationCooldown] = useState(0);

  useEffect(() => {
    if (verificationCooldown <= 0) return;
    const timer = window.setInterval(() => {
      setVerificationCooldown((prev) => (prev <= 1 ? 0 : prev - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [verificationCooldown]);

  const handleResendVerification = async () => {
    if (sendingVerification || verificationCooldown > 0) return;
    setSendingVerification(true);
    try {
      const msg = await authApi.resendVerification();
      toast.success(msg || 'Verification email sent! Please check your inbox.');
      setVerificationCooldown(60);
    } catch (error) {
      toast.error(parseApiError(error, 'Could not send verification email. Please try again.').message);
    } finally {
      setSendingVerification(false);
    }
  };

  const profileForm = useForm<ProfileFormValues>({
    resolver: zodResolver(profileSchema),
    mode: 'onChange',
    delayError: 300,
    defaultValues: {
      fullName: user?.fullName ?? '',
      phone: user?.phone ?? '',
    },
  });

  const passwordForm = useForm<PasswordFormValues>({
    resolver: zodResolver(passwordSchema),
    mode: 'onChange',
    delayError: 300,
    defaultValues: {
      currentPassword: '',
      newPassword: '',
      confirmNewPassword: '',
    },
  });

  useEffect(() => {
    if (user) {
      profileForm.reset({
        fullName: user.fullName,
        phone: user.phone ?? '',
      });
    }
  }, [user, profileForm]);

  const watchedNewPassword = passwordForm.watch('newPassword');
  const strength = evaluatePasswordStrength(watchedNewPassword || '');

  if (!user) {
    return <SkeletonLoader variant="form" rows={4} />;
  }

  const handleProfileSubmit = async (values: ProfileFormValues) => {
    setProfileServerError(null);
    try {
      const updated = await authApi.updateMyProfile({
        fullName: values.fullName.trim(),
        phone: values.phone?.trim() || undefined,
      });
      updateCurrentUser(updated);
      toast.success('Profile updated successfully.');
    } catch (error) {
      const parsed = parseApiError(error, 'Failed to update profile.');
      setProfileServerError(parsed.message);
      Object.entries(parsed.fieldErrors).forEach(([field, msg]) => {
        if (field === 'fullName' || field === 'phone') {
          profileForm.setError(field, { message: msg });
        }
      });
    }
  };

  const handlePasswordSubmit = async (values: PasswordFormValues) => {
    setPasswordServerError(null);
    try {
      const message = await authApi.changeMyPassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      });
      passwordForm.reset();
      toast.success(message || 'Password updated. Active sessions on other devices were revoked.');
    } catch (error) {
      const parsed = parseApiError(error, 'Failed to change password.');
      setPasswordServerError(parsed.message);
      if (parsed.errorCode === 'INVALID_CURRENT_PASSWORD') {
        passwordForm.setError('currentPassword', { message: parsed.message });
      }
      if (parsed.errorCode === 'SAME_PASSWORD') {
        passwordForm.setError('newPassword', { message: parsed.message });
      }
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">My Profile &amp; Security</h1>
        <p className="mt-1 text-sm text-slate-600">
          Manage your contact details and keep your JobFit credentials secure.
        </p>
      </div>

      {/* Account Overview Banner */}
      <section className="card p-5 sm:p-6">
        <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-center gap-4">
            <div className="flex h-14 w-14 shrink-0 items-center justify-center rounded-full bg-brand-100 text-brand-700">
              <UserCircle className="h-8 w-8" aria-hidden="true" />
            </div>
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="truncate text-lg font-bold text-slate-900">{user.fullName}</h2>
                <span
                  className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold ${ROLE_BADGE_CLASSES[user.role]}`}
                >
                  {ROLE_LABELS[user.role]}
                </span>
              </div>
              <div className="mt-1 flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-600 sm:text-sm">
                <span className="inline-flex items-center gap-1.5">
                  <Mail className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
                  {user.email}
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <Calendar className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
                  Joined {formatDate(user.createdAt)}
                </span>
              </div>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {user.emailVerified ? (
              <span className="inline-flex items-center gap-1.5 rounded-full border border-accent-200 bg-accent-50 px-3 py-1 text-xs font-semibold text-accent-800">
                <BadgeCheck className="h-4 w-4 text-accent-600" aria-hidden="true" />
                Email Verified
              </span>
            ) : (
              <>
                <span className="inline-flex items-center gap-1.5 rounded-full border border-amber-200 bg-amber-50 px-3 py-1 text-xs font-semibold text-amber-900">
                  <ShieldAlert className="h-4 w-4 text-amber-700" aria-hidden="true" />
                  Email Unverified
                </span>
                <button
                  type="button"
                  onClick={handleResendVerification}
                  disabled={sendingVerification || verificationCooldown > 0}
                  className="btn-primary py-1.5 text-xs"
                >
                  {sendingVerification ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
                  ) : (
                    <Send className="h-3.5 w-3.5" aria-hidden="true" />
                  )}
                  <span>
                    {sendingVerification
                      ? 'Sending...'
                      : verificationCooldown > 0
                        ? `Resend in ${verificationCooldown}s`
                        : 'Verify Your Email'}
                  </span>
                </button>
              </>
            )}
          </div>
        </div>

        {!user.emailVerified && (
          <div className="mt-4 flex flex-col gap-3 rounded-xl border border-amber-200 bg-amber-50/70 px-4 py-3 text-sm text-amber-950 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-start gap-2.5">
              <Mail className="mt-0.5 h-4 w-4 shrink-0 text-amber-700" aria-hidden="true" />
              <p className="text-xs leading-relaxed sm:text-sm">
                Your email address (<strong>{user.email}</strong>) is not verified yet. Click{' '}
                <strong>Verify Your Email</strong> to receive a fresh 24-hour verification link.
              </p>
            </div>
          </div>
        )}
      </section>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        {/* Edit Profile Form */}
        <section className="card p-6">
          <h2 className="text-base font-bold text-slate-900">Personal Information</h2>
          <p className="mt-1 text-xs text-slate-600">
            Email address is your unique account identifier and cannot be modified here.
          </p>

          <form
            onSubmit={profileForm.handleSubmit(handleProfileSubmit)}
            noValidate
            className="mt-5 space-y-4"
          >
            <FormErrorSummary
              serverError={profileServerError}
              fieldErrors={
                profileForm.formState.submitCount > 0
                  ? {
                      fullName: profileForm.formState.errors.fullName?.message,
                      phone: profileForm.formState.errors.phone?.message,
                    }
                  : undefined
              }
            />

            <div>
              <label htmlFor="profile-email" className="label-field">
                Email Address
              </label>
              <input
                id="profile-email"
                type="email"
                value={user.email}
                disabled
                className="input-field"
              />
            </div>

            <div>
              <label htmlFor="profile-full-name" className="label-field">
                Full Name
              </label>
              <input
                id="profile-full-name"
                type="text"
                aria-invalid={Boolean(profileForm.formState.errors.fullName)}
                aria-describedby={profileForm.formState.errors.fullName ? 'profile-name-err' : undefined}
                {...profileForm.register('fullName')}
                className={`input-field ${profileForm.formState.errors.fullName ? 'input-field-error' : ''}`}
              />
              {profileForm.formState.errors.fullName && (
                <p id="profile-name-err" className="mt-1.5 text-xs font-medium text-red-700">
                  {profileForm.formState.errors.fullName.message}
                </p>
              )}
            </div>

            <div>
              <label htmlFor="profile-phone" className="label-field">
                Phone Number
              </label>
              <input
                id="profile-phone"
                type="tel"
                placeholder="+84901234567"
                aria-invalid={Boolean(profileForm.formState.errors.phone)}
                aria-describedby={profileForm.formState.errors.phone ? 'profile-phone-err' : undefined}
                {...profileForm.register('phone')}
                className={`input-field ${profileForm.formState.errors.phone ? 'input-field-error' : ''}`}
              />
              {profileForm.formState.errors.phone && (
                <p id="profile-phone-err" className="mt-1.5 text-xs font-medium text-red-700">
                  {profileForm.formState.errors.phone.message}
                </p>
              )}
            </div>

            <div className="pt-2">
              <button
                type="submit"
                disabled={profileForm.formState.isSubmitting}
                className="btn-primary w-full sm:w-auto"
              >
                {profileForm.formState.isSubmitting ? (
                  <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                ) : (
                  <Save className="h-4 w-4" aria-hidden="true" />
                )}
                <span>{profileForm.formState.isSubmitting ? 'Saving...' : 'Save Changes'}</span>
              </button>
            </div>
          </form>
        </section>

        {/* Change Password Form */}
        <section className="card p-6">
          <h2 className="text-base font-bold text-slate-900">Change Password</h2>
          <p className="mt-1 text-xs text-slate-600">
            Updating your password immediately revokes active refresh tokens on other devices.
          </p>

          <form
            onSubmit={passwordForm.handleSubmit(handlePasswordSubmit)}
            noValidate
            className="mt-5 space-y-4"
          >
            <FormErrorSummary
              serverError={passwordServerError}
              fieldErrors={
                passwordForm.formState.submitCount > 0
                  ? {
                      currentPassword: passwordForm.formState.errors.currentPassword?.message,
                      newPassword: passwordForm.formState.errors.newPassword?.message,
                      confirmNewPassword: passwordForm.formState.errors.confirmNewPassword?.message,
                    }
                  : undefined
              }
            />

            <div>
              <label htmlFor="profile-current-password" className="label-field">
                Current Password
              </label>
              <input
                id="profile-current-password"
                type="password"
                autoComplete="current-password"
                aria-invalid={Boolean(passwordForm.formState.errors.currentPassword)}
                {...passwordForm.register('currentPassword')}
                className={`input-field ${
                  passwordForm.formState.errors.currentPassword ? 'input-field-error' : ''
                }`}
              />
              {passwordForm.formState.errors.currentPassword && (
                <p className="mt-1.5 text-xs font-medium text-red-700">
                  {passwordForm.formState.errors.currentPassword.message}
                </p>
              )}
            </div>

            <div>
              <label htmlFor="profile-new-password" className="label-field">
                New Password
              </label>
              <input
                id="profile-new-password"
                type="password"
                autoComplete="new-password"
                aria-invalid={Boolean(passwordForm.formState.errors.newPassword)}
                {...passwordForm.register('newPassword')}
                className={`input-field ${
                  passwordForm.formState.errors.newPassword ? 'input-field-error' : ''
                }`}
              />
              {watchedNewPassword && (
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
              {passwordForm.formState.errors.newPassword && (
                <p className="mt-1.5 text-xs font-medium text-red-700">
                  {passwordForm.formState.errors.newPassword.message}
                </p>
              )}
            </div>

            <div>
              <label htmlFor="profile-confirm-new-password" className="label-field">
                Confirm New Password
              </label>
              <input
                id="profile-confirm-new-password"
                type="password"
                autoComplete="new-password"
                aria-invalid={Boolean(passwordForm.formState.errors.confirmNewPassword)}
                {...passwordForm.register('confirmNewPassword')}
                className={`input-field ${
                  passwordForm.formState.errors.confirmNewPassword ? 'input-field-error' : ''
                }`}
              />
              {passwordForm.formState.errors.confirmNewPassword && (
                <p className="mt-1.5 text-xs font-medium text-red-700">
                  {passwordForm.formState.errors.confirmNewPassword.message}
                </p>
              )}
            </div>

            <div className="pt-2">
              <button
                type="submit"
                disabled={passwordForm.formState.isSubmitting}
                className="btn-accent w-full sm:w-auto"
              >
                {passwordForm.formState.isSubmitting ? (
                  <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                ) : (
                  <KeyRound className="h-4 w-4" aria-hidden="true" />
                )}
                <span>
                  {passwordForm.formState.isSubmitting ? 'Updating Password...' : 'Update Password'}
                </span>
              </button>
            </div>
          </form>
        </section>
      </div>
    </div>
  );
}

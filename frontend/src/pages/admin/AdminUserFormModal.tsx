import { useEffect, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { Loader2, UserCog, UserPlus, X } from 'lucide-react';
import { useForm } from 'react-hook-form';
import toast from 'react-hot-toast';
import { z } from 'zod';
import { adminApi } from '@/api/adminApi';
import { FormErrorSummary } from '@/components/FormErrorSummary';
import type { AdminUser, Role } from '@/types';
import { parseApiError } from '@/utils/errorUtils';

const PHONE_REGEX = /^(\+?[0-9\s\-()]{8,20})?$/;
const STRONG_PASSWORD_REGEX = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z\d]).{8,72}$/;
const ROLES: readonly Role[] = ['ADMIN', 'STAFF', 'EMPLOYER', 'JOB_SEEKER'];

const createUserSchema = z.object({
  email: z
    .string()
    .trim()
    .min(1, 'Email address is required.')
    .email('Please enter a valid email address.')
    .max(255, 'Email must not exceed 255 characters.'),
  password: z
    .string()
    .regex(
      STRONG_PASSWORD_REGEX,
      'Password must be 8–72 characters with uppercase, lowercase, number, and special character.',
    ),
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
  role: z.enum(['ADMIN', 'STAFF', 'EMPLOYER', 'JOB_SEEKER']),
  active: z.boolean(),
  emailVerified: z.boolean(),
});

const editUserSchema = createUserSchema.omit({ email: true, password: true });

type CreateUserFormValues = z.infer<typeof createUserSchema>;
type EditUserFormValues = z.infer<typeof editUserSchema>;

interface AdminUserFormModalProps {
  open: boolean;
  editingUser: AdminUser | null;
  currentAdminId: number | undefined;
  onClose: () => void;
  onSaved: () => void;
}

/**
 * Accessible modal form for creating a new user with any RBAC role or editing an existing user.
 * Preserves user input on server validation/conflict errors (400/409).
 */
export function AdminUserFormModal({
  open,
  editingUser,
  currentAdminId,
  onClose,
  onSaved,
}: AdminUserFormModalProps) {
  const isEditMode = Boolean(editingUser);
  const isEditingSelf = Boolean(editingUser && currentAdminId && editingUser.id === currentAdminId);
  const [serverError, setServerError] = useState<string | null>(null);

  const createForm = useForm<CreateUserFormValues>({
    resolver: zodResolver(createUserSchema),
    mode: 'onChange',
    delayError: 300,
    defaultValues: {
      email: '',
      password: '',
      fullName: '',
      phone: '',
      role: 'JOB_SEEKER',
      active: true,
      emailVerified: true,
    },
  });

  const editForm = useForm<EditUserFormValues>({
    resolver: zodResolver(editUserSchema),
    mode: 'onChange',
    delayError: 300,
    defaultValues: {
      fullName: '',
      phone: '',
      role: 'JOB_SEEKER',
      active: true,
      emailVerified: true,
    },
  });

  useEffect(() => {
    if (!open) return;
    setServerError(null);
    if (editingUser) {
      editForm.reset({
        fullName: editingUser.fullName,
        phone: editingUser.phone ?? '',
        role: editingUser.role,
        active: editingUser.active,
        emailVerified: editingUser.emailVerified,
      });
    } else {
      createForm.reset({
        email: '',
        password: '',
        fullName: '',
        phone: '',
        role: 'JOB_SEEKER',
        active: true,
        emailVerified: true,
      });
    }
  }, [open, editingUser, createForm, editForm]);

  const isSubmitting = isEditMode
    ? editForm.formState.isSubmitting
    : createForm.formState.isSubmitting;

  useEffect(() => {
    if (!open) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !isSubmitting) onClose();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [open, isSubmitting, onClose]);

  if (!open) return null;

  const handleCreateSubmit = async (values: CreateUserFormValues) => {
    setServerError(null);
    try {
      await adminApi.createUser({
        email: values.email.trim(),
        password: values.password,
        fullName: values.fullName.trim(),
        phone: values.phone?.trim() || undefined,
        role: values.role,
        active: values.active,
        emailVerified: values.emailVerified,
      });
      toast.success(`User ${values.email.trim()} created successfully.`);
      onSaved();
      onClose();
    } catch (error) {
      const parsed = parseApiError(error, 'Failed to create user.');
      setServerError(parsed.message);
      if (parsed.errorCode === 'DUPLICATE_EMAIL') {
        createForm.setError('email', { message: parsed.message });
      }
      Object.entries(parsed.fieldErrors).forEach(([field, msg]) => {
        if (field in values) {
          createForm.setError(field as keyof CreateUserFormValues, { message: msg });
        }
      });
    }
  };

  const handleEditSubmit = async (values: EditUserFormValues) => {
    if (!editingUser) return;
    setServerError(null);
    try {
      await adminApi.updateUser(editingUser.id, {
        fullName: values.fullName.trim(),
        phone: values.phone?.trim() || undefined,
        role: values.role,
        active: values.active,
        emailVerified: values.emailVerified,
      });
      toast.success(`Updated account for ${editingUser.email}.`);
      onSaved();
      onClose();
    } catch (error) {
      const parsed = parseApiError(error, 'Failed to update user.');
      setServerError(parsed.message);
      Object.entries(parsed.fieldErrors).forEach(([field, msg]) => {
        if (field in values) {
          editForm.setError(field as keyof EditUserFormValues, { message: msg });
        }
      });
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4 backdrop-blur-xs"
      role="dialog"
      aria-modal="true"
      aria-labelledby="admin-user-modal-title"
    >
      <div className="max-h-[90vh] w-full max-w-lg overflow-y-auto rounded-xl border border-surface-border bg-white p-6 shadow-elevated">
        <div className="flex items-center justify-between gap-3 border-b border-surface-border pb-4">
          <div className="flex items-center gap-2.5">
            <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-brand-100 text-brand-700">
              {isEditMode ? (
                <UserCog className="h-5 w-5" aria-hidden="true" />
              ) : (
                <UserPlus className="h-5 w-5" aria-hidden="true" />
              )}
            </span>
            <div>
              <h2 id="admin-user-modal-title" className="text-base font-bold text-slate-900">
                {isEditMode ? 'Edit User Account' : 'Create New User'}
              </h2>
              {editingUser && (
                <p className="text-xs text-slate-600">{editingUser.email}</p>
              )}
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close user modal"
            className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700 focus:outline-none focus:ring-2 focus:ring-brand-500"
          >
            <X className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>

        {isEditMode ? (
          <form onSubmit={editForm.handleSubmit(handleEditSubmit)} noValidate className="mt-5 space-y-4">
            <FormErrorSummary
              serverError={serverError}
              fieldErrors={
                editForm.formState.submitCount > 0
                  ? {
                      fullName: editForm.formState.errors.fullName?.message,
                      phone: editForm.formState.errors.phone?.message,
                      role: editForm.formState.errors.role?.message,
                    }
                  : undefined
              }
            />

            <div>
              <label htmlFor="edit-user-full-name" className="label-field">
                Full Name
              </label>
              <input
                id="edit-user-full-name"
                type="text"
                aria-invalid={Boolean(editForm.formState.errors.fullName)}
                {...editForm.register('fullName')}
                className={`input-field ${editForm.formState.errors.fullName ? 'input-field-error' : ''}`}
              />
              {editForm.formState.errors.fullName && (
                <p className="mt-1 text-xs font-medium text-red-700">
                  {editForm.formState.errors.fullName.message}
                </p>
              )}
            </div>

            <div>
              <label htmlFor="edit-user-phone" className="label-field">
                Phone Number <span className="font-normal text-slate-500">(optional)</span>
              </label>
              <input
                id="edit-user-phone"
                type="tel"
                placeholder="+84901234567"
                aria-invalid={Boolean(editForm.formState.errors.phone)}
                {...editForm.register('phone')}
                className={`input-field ${editForm.formState.errors.phone ? 'input-field-error' : ''}`}
              />
              {editForm.formState.errors.phone && (
                <p className="mt-1 text-xs font-medium text-red-700">
                  {editForm.formState.errors.phone.message}
                </p>
              )}
            </div>

            <div>
              <label htmlFor="edit-user-role" className="label-field">
                Role
              </label>
              <select
                id="edit-user-role"
                disabled={isEditingSelf}
                {...editForm.register('role')}
                className="input-field"
              >
                {ROLES.map((role) => (
                  <option key={role} value={role}>
                    {role}
                  </option>
                ))}
              </select>
              {isEditingSelf && (
                <p className="mt-1 text-xs text-slate-500">
                  Administrators cannot demote their own ADMIN role.
                </p>
              )}
            </div>

            <div className="grid grid-cols-1 gap-3 rounded-lg border border-surface-border bg-surface-muted p-3.5 sm:grid-cols-2">
              <label className="flex cursor-pointer items-center gap-2.5 text-sm font-medium text-slate-800">
                <input
                  type="checkbox"
                  disabled={isEditingSelf}
                  {...editForm.register('active')}
                  className="h-4 w-4 rounded border-slate-300 text-brand-700 focus:ring-brand-500"
                />
                <span>Account Active</span>
              </label>
              <label className="flex cursor-pointer items-center gap-2.5 text-sm font-medium text-slate-800">
                <input
                  type="checkbox"
                  {...editForm.register('emailVerified')}
                  className="h-4 w-4 rounded border-slate-300 text-accent-600 focus:ring-accent-500"
                />
                <span>Email Verified</span>
              </label>
            </div>

            <div className="flex flex-col-reverse gap-2 pt-3 sm:flex-row sm:justify-end">
              <button type="button" onClick={onClose} disabled={isSubmitting} className="btn-secondary">
                Cancel
              </button>
              <button type="submit" disabled={isSubmitting} className="btn-primary">
                {isSubmitting && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
                <span>{isSubmitting ? 'Saving...' : 'Save Changes'}</span>
              </button>
            </div>
          </form>
        ) : (
          <form onSubmit={createForm.handleSubmit(handleCreateSubmit)} noValidate className="mt-5 space-y-4">
            <FormErrorSummary
              serverError={serverError}
              fieldErrors={
                createForm.formState.submitCount > 0
                  ? {
                      email: createForm.formState.errors.email?.message,
                      password: createForm.formState.errors.password?.message,
                      fullName: createForm.formState.errors.fullName?.message,
                      phone: createForm.formState.errors.phone?.message,
                      role: createForm.formState.errors.role?.message,
                    }
                  : undefined
              }
            />

            <div>
              <label htmlFor="create-user-email" className="label-field">
                Email Address
              </label>
              <input
                id="create-user-email"
                type="email"
                placeholder="new.member@jobfit.vn"
                aria-invalid={Boolean(createForm.formState.errors.email)}
                {...createForm.register('email')}
                className={`input-field ${createForm.formState.errors.email ? 'input-field-error' : ''}`}
              />
              {createForm.formState.errors.email && (
                <p className="mt-1 text-xs font-medium text-red-700">
                  {createForm.formState.errors.email.message}
                </p>
              )}
            </div>

            <div>
              <label htmlFor="create-user-password" className="label-field">
                Temporary Password
              </label>
              <input
                id="create-user-password"
                type="password"
                placeholder="Min 8 chars, upper, lower, digit, symbol"
                aria-invalid={Boolean(createForm.formState.errors.password)}
                {...createForm.register('password')}
                className={`input-field ${createForm.formState.errors.password ? 'input-field-error' : ''}`}
              />
              {createForm.formState.errors.password && (
                <p className="mt-1 text-xs font-medium text-red-700">
                  {createForm.formState.errors.password.message}
                </p>
              )}
            </div>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div>
                <label htmlFor="create-user-full-name" className="label-field">
                  Full Name
                </label>
                <input
                  id="create-user-full-name"
                  type="text"
                  placeholder="Nguyen Van A"
                  aria-invalid={Boolean(createForm.formState.errors.fullName)}
                  {...createForm.register('fullName')}
                  className={`input-field ${createForm.formState.errors.fullName ? 'input-field-error' : ''}`}
                />
                {createForm.formState.errors.fullName && (
                  <p className="mt-1 text-xs font-medium text-red-700">
                    {createForm.formState.errors.fullName.message}
                  </p>
                )}
              </div>

              <div>
                <label htmlFor="create-user-phone" className="label-field">
                  Phone <span className="font-normal text-slate-500">(optional)</span>
                </label>
                <input
                  id="create-user-phone"
                  type="tel"
                  placeholder="+84901234567"
                  aria-invalid={Boolean(createForm.formState.errors.phone)}
                  {...createForm.register('phone')}
                  className={`input-field ${createForm.formState.errors.phone ? 'input-field-error' : ''}`}
                />
                {createForm.formState.errors.phone && (
                  <p className="mt-1 text-xs font-medium text-red-700">
                    {createForm.formState.errors.phone.message}
                  </p>
                )}
              </div>
            </div>

            <div>
              <label htmlFor="create-user-role" className="label-field">
                Role
              </label>
              <select id="create-user-role" {...createForm.register('role')} className="input-field">
                {ROLES.map((role) => (
                  <option key={role} value={role}>
                    {role}
                  </option>
                ))}
              </select>
            </div>

            <div className="grid grid-cols-1 gap-3 rounded-lg border border-surface-border bg-surface-muted p-3.5 sm:grid-cols-2">
              <label className="flex cursor-pointer items-center gap-2.5 text-sm font-medium text-slate-800">
                <input
                  type="checkbox"
                  {...createForm.register('active')}
                  className="h-4 w-4 rounded border-slate-300 text-brand-700 focus:ring-brand-500"
                />
                <span>Account Active</span>
              </label>
              <label className="flex cursor-pointer items-center gap-2.5 text-sm font-medium text-slate-800">
                <input
                  type="checkbox"
                  {...createForm.register('emailVerified')}
                  className="h-4 w-4 rounded border-slate-300 text-accent-600 focus:ring-accent-500"
                />
                <span>Email Verified</span>
              </label>
            </div>

            <div className="flex flex-col-reverse gap-2 pt-3 sm:flex-row sm:justify-end">
              <button type="button" onClick={onClose} disabled={isSubmitting} className="btn-secondary">
                Cancel
              </button>
              <button type="submit" disabled={isSubmitting} className="btn-primary">
                {isSubmitting && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
                <span>{isSubmitting ? 'Creating...' : 'Create User'}</span>
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}

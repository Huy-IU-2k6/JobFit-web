import type { Role } from '@/types';

export const ROLE_LABELS: Record<Role, string> = {
  ADMIN: 'Administrator',
  STAFF: 'Agency Staff',
  EMPLOYER: 'Employer',
  JOB_SEEKER: 'Job Seeker',
};

/**
 * WCAG AA compliant badge color classes for each RBAC role.
 */
export const ROLE_BADGE_CLASSES: Record<Role, string> = {
  ADMIN: 'bg-brand-100 text-brand-800 border-brand-200',
  STAFF: 'bg-sky-100 text-sky-900 border-sky-200',
  EMPLOYER: 'bg-amber-100 text-amber-900 border-amber-200',
  JOB_SEEKER: 'bg-accent-100 text-accent-800 border-accent-200',
};

/**
 * Formats an ISO timestamp from Spring Boot (LocalDateTime) into a readable local date/time string.
 */
export function formatDateTime(isoString: string | null | undefined): string {
  if (!isoString) return '—';
  const normalized = isoString.endsWith('Z') || /[+-]\d{2}:\d{2}$/.test(isoString)
    ? isoString
    : `${isoString}Z`;
  const date = new Date(normalized);
  if (Number.isNaN(date.getTime())) return isoString;
  return new Intl.DateTimeFormat('en-GB', {
    year: 'numeric',
    month: 'short',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

/**
 * Formats an ISO timestamp into a concise date string (e.g. "07 Dec 2026").
 */
export function formatDate(isoString: string | null | undefined): string {
  if (!isoString) return '—';
  const normalized = isoString.endsWith('Z') || /[+-]\d{2}:\d{2}$/.test(isoString)
    ? isoString
    : `${isoString}Z`;
  const date = new Date(normalized);
  if (Number.isNaN(date.getTime())) return isoString;
  return new Intl.DateTimeFormat('en-GB', {
    year: 'numeric',
    month: 'short',
    day: '2-digit',
  }).format(date);
}

/**
 * Escapes special RegExp characters for safe keyword highlighting.
 */
export function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

export interface PasswordStrengthResult {
  score: number;
  label: 'Very Weak' | 'Weak' | 'Fair' | 'Strong';
  barColor: string;
  checks: {
    length: boolean;
    upperAndLower: boolean;
    number: boolean;
    special: boolean;
  };
}

/**
 * Evaluates password strength against the backend strong-password regex rules.
 */
export function evaluatePasswordStrength(password: string): PasswordStrengthResult {
  const checks = {
    length: password.length >= 8 && password.length <= 72,
    upperAndLower: /[a-z]/.test(password) && /[A-Z]/.test(password),
    number: /\d/.test(password),
    special: /[^A-Za-z\d]/.test(password),
  };
  const score = Object.values(checks).filter(Boolean).length;

  if (score <= 1) {
    return { score, label: 'Very Weak', barColor: 'bg-red-600', checks };
  }
  if (score === 2) {
    return { score, label: 'Weak', barColor: 'bg-amber-500', checks };
  }
  if (score === 3) {
    return { score, label: 'Fair', barColor: 'bg-brand-500', checks };
  }
  return { score, label: 'Strong', barColor: 'bg-accent-600', checks };
}

/**
 * Returns the landing route associated with a user's RBAC role.
 */
export function getDefaultRouteForRole(role: Role): string {
  switch (role) {
    case 'ADMIN':
      return '/admin/users';
    case 'STAFF':
      return '/staff/moderation';
    case 'EMPLOYER':
      return '/employer/jobs';
    case 'JOB_SEEKER':
    default:
      return '/jobs';
  }
}

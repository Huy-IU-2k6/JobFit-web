import type { ApplicationStatus, InterviewMode, InterviewStatus } from '@/types/pipeline';

/**
 * Interview and application times are local wall-clock times (Asia/Ho_Chi_Minh) sent without an offset.
 * They are parsed as local time, never as UTC, so the displayed hour matches what the employer booked.
 */
function parseLocal(value: string | null | undefined): Date | null {
  if (!value) return null;
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?/.exec(value);
  if (!match) {
    const fallback = new Date(value);
    return Number.isNaN(fallback.getTime()) ? null : fallback;
  }
  const [, y, mo, d, h, mi, s] = match;
  return new Date(Number(y), Number(mo) - 1, Number(d), Number(h), Number(mi), Number(s ?? 0));
}

/** Formats a local wall-clock timestamp, e.g. "Wed, 09 Dec 2026, 14:00". */
export function formatLocalDateTime(value: string | null | undefined): string {
  const date = parseLocal(value);
  if (!date) return '—';
  return new Intl.DateTimeFormat('en-GB', {
    weekday: 'short',
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(date);
}

/** Formats a local wall-clock time as "14:00". */
export function formatLocalTime(value: string | null | undefined): string {
  const date = parseLocal(value);
  if (!date) return '—';
  return new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit', hour12: false }).format(date);
}

/** Formats a date-only value ("2026-12-31") as "31 Dec 2026". */
export function formatLocalDate(value: string | null | undefined): string {
  const date = parseLocal(value && value.length === 10 ? `${value}T00:00` : value);
  if (!date) return '—';
  return new Intl.DateTimeFormat('en-GB', { day: '2-digit', month: 'short', year: 'numeric' }).format(date);
}

/** Relative time for notifications ("5 min ago", "3 h ago", then a date). */
export function formatRelative(value: string | null | undefined, now: Date = new Date()): string {
  const date = parseLocal(value);
  if (!date) return '—';
  const diffMinutes = Math.round((now.getTime() - date.getTime()) / 60_000);
  if (diffMinutes < 1) return 'just now';
  if (diffMinutes < 60) return `${diffMinutes} min ago`;
  const diffHours = Math.round(diffMinutes / 60);
  if (diffHours < 24) return `${diffHours} h ago`;
  const diffDays = Math.round(diffHours / 24);
  if (diffDays < 7) return `${diffDays} d ago`;
  return formatLocalDate(value);
}

/** Converts a Date to the "YYYY-MM-DDTHH:mm" value used by datetime-local inputs and the API. */
export function toLocalInputValue(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

/** Adds minutes to a "YYYY-MM-DDTHH:mm" value. */
export function addMinutesToLocal(value: string, minutes: number): string {
  const date = parseLocal(value);
  if (!date) return value;
  return toLocalInputValue(new Date(date.getTime() + minutes * 60_000));
}

/** Minutes between two local values (negative when end is before start). */
export function minutesBetween(start: string, end: string): number {
  const s = parseLocal(start);
  const e = parseLocal(end);
  if (!s || !e) return 0;
  return Math.round((e.getTime() - s.getTime()) / 60_000);
}

/** Whether a local value is in the past relative to now. */
export function isPastLocal(value: string): boolean {
  const date = parseLocal(value);
  return !date || date.getTime() <= Date.now();
}

export const APPLICATION_STATUS_LABELS: Record<ApplicationStatus, string> = {
  SUBMITTED: 'Submitted',
  REVIEWING: 'Reviewing',
  SHORTLISTED: 'Shortlisted',
  INTERVIEW_SCHEDULED: 'Interview Scheduled',
  OFFERED: 'Offered',
  HIRED: 'Hired',
  REJECTED: 'Rejected',
  WITHDRAWN: 'Withdrawn',
};

/** WCAG AA badge colors per application status. */
export const APPLICATION_STATUS_CLASSES: Record<ApplicationStatus, string> = {
  SUBMITTED: 'bg-slate-100 text-slate-800 border-slate-200',
  REVIEWING: 'bg-sky-100 text-sky-900 border-sky-200',
  SHORTLISTED: 'bg-brand-100 text-brand-800 border-brand-200',
  INTERVIEW_SCHEDULED: 'bg-amber-100 text-amber-900 border-amber-200',
  OFFERED: 'bg-violet-100 text-violet-900 border-violet-200',
  HIRED: 'bg-accent-100 text-accent-800 border-accent-200',
  REJECTED: 'bg-red-100 text-red-800 border-red-200',
  WITHDRAWN: 'bg-slate-200 text-slate-700 border-slate-300',
};

/** Verb shown on employer action buttons for each target status. */
export const APPLICATION_ACTION_LABELS: Partial<Record<ApplicationStatus, string>> = {
  REVIEWING: 'Start Review',
  SHORTLISTED: 'Shortlist',
  OFFERED: 'Make Offer',
  HIRED: 'Mark Hired',
  REJECTED: 'Reject',
};

export const INTERVIEW_STATUS_LABELS: Record<InterviewStatus, string> = {
  SCHEDULED: 'Scheduled',
  COMPLETED: 'Completed',
  CANCELLED: 'Cancelled',
  NO_SHOW: 'No-show',
};

export const INTERVIEW_STATUS_CLASSES: Record<InterviewStatus, string> = {
  SCHEDULED: 'bg-brand-100 text-brand-800 border-brand-200',
  COMPLETED: 'bg-accent-100 text-accent-800 border-accent-200',
  CANCELLED: 'bg-slate-200 text-slate-700 border-slate-300',
  NO_SHOW: 'bg-red-100 text-red-800 border-red-200',
};

export const INTERVIEW_MODE_LABELS: Record<InterviewMode, string> = {
  ONLINE: 'Online meeting',
  ONSITE: 'On-site',
  PHONE: 'Phone call',
};

/** Color band for a 0–100 match score. */
export function matchScoreClasses(score: number): string {
  if (score >= 80) return 'bg-accent-100 text-accent-800 border-accent-200';
  if (score >= 60) return 'bg-brand-100 text-brand-800 border-brand-200';
  if (score >= 40) return 'bg-amber-100 text-amber-900 border-amber-200';
  return 'bg-red-100 text-red-800 border-red-200';
}

/** Formats a byte size as "1.2 MB". */
export function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

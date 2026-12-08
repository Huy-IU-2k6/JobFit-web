import { useEffect, useMemo, useState } from 'react';
import { AlertTriangle, CalendarCheck, CheckCircle2, Loader2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { interviewApi } from '@/api/interviewApi';
import type { AvailabilityResult, Interview, InterviewMode } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import {
  INTERVIEW_MODE_LABELS,
  addMinutesToLocal,
  formatLocalDateTime,
  formatLocalTime,
  isPastLocal,
  minutesBetween,
  toLocalInputValue,
} from '@/utils/pipelineFormat';
import { Modal } from './Modal';

interface InterviewSchedulerModalProps {
  open: boolean;
  applicationId: number;
  candidateName: string;
  jobTitle: string;
  /** When provided the dialog reschedules this interview instead of booking a new one. */
  interview?: Interview | null;
  onClose: () => void;
  onSaved: (interview: Interview) => void;
}

const DURATIONS = [30, 45, 60, 90, 120];
const PLACEHOLDERS: Record<InterviewMode, string> = {
  ONLINE: 'https://meet.google.com/abc-defg-hij',
  ONSITE: 'TechViet HQ, 123 Nguyen Hue, District 1, HCMC',
  PHONE: '+84 28 3820 9900',
};

function defaultStart(): string {
  const date = new Date();
  date.setDate(date.getDate() + 1);
  date.setHours(10, 0, 0, 0);
  return toLocalInputValue(date);
}

/**
 * Interview booking / rescheduling dialog with client-side validation (future start, 15 min–8 h) and a
 * debounced live availability check against both the interviewer's and the candidate's calendars.
 * The server remains authoritative: an overlap still returns HTTP 409 INTERVIEW_CONFLICT.
 */
export function InterviewSchedulerModal({
  open,
  applicationId,
  candidateName,
  jobTitle,
  interview,
  onClose,
  onSaved,
}: InterviewSchedulerModalProps) {
  const [start, setStart] = useState(defaultStart);
  const [duration, setDuration] = useState(60);
  const [mode, setMode] = useState<InterviewMode>('ONLINE');
  const [location, setLocation] = useState('');
  const [availability, setAvailability] = useState<AvailabilityResult | null>(null);
  const [checking, setChecking] = useState(false);
  const [saving, setSaving] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    setServerError(null);
    setAvailability(null);
    if (interview) {
      setStart(interview.scheduledStart.slice(0, 16));
      const minutes = minutesBetween(interview.scheduledStart, interview.scheduledEnd);
      setDuration(minutes > 0 ? minutes : 60);
      setMode(interview.mode);
      setLocation(interview.locationOrLink);
    } else {
      setStart(defaultStart());
      setDuration(60);
      setMode('ONLINE');
      setLocation('');
    }
  }, [open, interview]);

  const end = useMemo(() => addMinutesToLocal(start, duration), [start, duration]);

  const clientError = useMemo(() => {
    if (!start) return 'Choose a start time.';
    if (isPastLocal(start)) return 'The interview must start in the future.';
    if (duration < 15 || duration > 480) return 'Duration must be between 15 minutes and 8 hours.';
    if (!location.trim()) return 'Add a meeting link, address, or phone number.';
    if (mode === 'ONLINE' && !/^https?:\/\/\S{3,}$/i.test(location.trim())) {
      return 'Online interviews need a link starting with http:// or https://.';
    }
    return null;
  }, [start, duration, location, mode]);

  // Debounced live availability check (only once the time window itself is valid).
  useEffect(() => {
    if (!open || !start || isPastLocal(start) || duration < 15) {
      setAvailability(null);
      return undefined;
    }
    // `active` guards against a slower, older response overwriting the result for the latest slot.
    let active = true;
    setChecking(true);
    const timer = setTimeout(() => {
      interviewApi
        .availability(applicationId, `${start}:00`, `${end}:00`, interview?.id)
        .then((result) => {
          if (active) setAvailability(result);
        })
        .catch(() => {
          if (active) setAvailability(null);
        })
        .finally(() => {
          if (active) setChecking(false);
        });
    }, 400);
    return () => {
      active = false;
      clearTimeout(timer);
      setChecking(false);
    };
  }, [open, applicationId, start, end, duration, interview?.id]);

  const save = async () => {
    if (clientError) return;
    setSaving(true);
    setServerError(null);
    const payload = {
      scheduledStart: `${start}:00`,
      scheduledEnd: `${end}:00`,
      mode,
      locationOrLink: location.trim(),
    };
    try {
      const saved = interview
        ? await interviewApi.reschedule(interview.id, payload)
        : await interviewApi.schedule({ applicationId, ...payload });
      toast.success(interview ? 'Interview rescheduled. The candidate was notified.' : 'Interview booked. The candidate was notified.');
      onSaved(saved);
      onClose();
    } catch (err) {
      const parsed = parseApiError(err, 'The interview could not be saved.');
      setServerError(parsed.errorCode === 'INTERVIEW_CONFLICT' ? `Time conflict (409): ${parsed.message}` : parsed.message);
    } finally {
      setSaving(false);
    }
  };

  const conflicts = availability?.conflicts ?? [];

  return (
    <Modal
      open={open}
      title={interview ? 'Reschedule Interview' : 'Schedule Interview'}
      subtitle={`${candidateName} · ${jobTitle}`}
      onClose={onClose}
      busy={saving}
      footer={
        <>
          <button type="button" className="btn-secondary" onClick={onClose} disabled={saving}>
            Cancel
          </button>
          <button type="button" className="btn-primary" onClick={save} disabled={saving || Boolean(clientError)}>
            {saving ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> : <CalendarCheck className="h-4 w-4" aria-hidden="true" />}
            {interview ? 'Save New Time' : 'Book Interview'}
          </button>
        </>
      }
    >
      <div className="space-y-4">
        {serverError && (
          <p role="alert" className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm font-medium text-red-800">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
            {serverError}
          </p>
        )}

        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="iv-start" className="label-field">Start</label>
            <input
              id="iv-start"
              type="datetime-local"
              className="input-field"
              value={start}
              min={toLocalInputValue(new Date())}
              onChange={(e) => setStart(e.target.value)}
              disabled={saving}
            />
          </div>
          <div>
            <label htmlFor="iv-duration" className="label-field">Duration</label>
            <select
              id="iv-duration"
              className="input-field"
              value={duration}
              onChange={(e) => setDuration(Number(e.target.value))}
              disabled={saving}
            >
              {Array.from(new Set([...DURATIONS, duration])).sort((a, b) => a - b).map((d) => (
                <option key={d} value={d}>
                  {d < 60 ? `${d} minutes` : `${d / 60} hour${d === 60 ? '' : 's'}`}
                </option>
              ))}
            </select>
            <p className="mt-1 text-xs text-slate-500">Ends at {formatLocalTime(end)}</p>
          </div>
        </div>

        <fieldset>
          <legend className="label-field">Mode</legend>
          <div className="grid grid-cols-3 gap-2">
            {(Object.keys(INTERVIEW_MODE_LABELS) as InterviewMode[]).map((m) => (
              <label
                key={m}
                className={`flex cursor-pointer items-center justify-center rounded-lg border px-2 py-2 text-center text-sm font-medium transition-colors ${
                  mode === m ? 'border-brand-700 bg-brand-50 text-brand-800' : 'border-slate-300 text-slate-700 hover:bg-slate-50'
                }`}
              >
                <input type="radio" name="iv-mode" className="sr-only" checked={mode === m} onChange={() => setMode(m)} disabled={saving} />
                {INTERVIEW_MODE_LABELS[m]}
              </label>
            ))}
          </div>
        </fieldset>

        <div>
          <label htmlFor="iv-location" className="label-field">
            {mode === 'ONLINE' ? 'Meeting link' : mode === 'PHONE' ? 'Phone number' : 'Address'}
          </label>
          <input
            id="iv-location"
            className="input-field"
            maxLength={500}
            placeholder={PLACEHOLDERS[mode]}
            value={location}
            onChange={(e) => setLocation(e.target.value)}
            disabled={saving}
          />
        </div>

        {clientError ? (
          <p className="text-sm text-slate-600">{clientError}</p>
        ) : checking ? (
          <p className="flex items-center gap-2 text-sm text-slate-600">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> Checking availability…
          </p>
        ) : availability && availability.available ? (
          <p className="flex items-center gap-2 rounded-lg border border-accent-200 bg-accent-50 px-3 py-2 text-sm font-medium text-accent-800">
            <CheckCircle2 className="h-4 w-4" aria-hidden="true" /> You and the candidate are both free at this time.
          </p>
        ) : conflicts.length > 0 ? (
          <div role="alert" className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-900">
            <p className="flex items-center gap-2 font-semibold">
              <AlertTriangle className="h-4 w-4" aria-hidden="true" /> This slot overlaps an existing interview
            </p>
            <ul className="mt-1 list-disc pl-6">
              {conflicts.map((c) => (
                <li key={`${c.party}-${c.interviewId}`}>
                  {c.party === 'INTERVIEWER' ? 'You' : 'The candidate'}: {formatLocalDateTime(c.scheduledStart)}–{formatLocalTime(c.scheduledEnd)}
                </li>
              ))}
            </ul>
          </div>
        ) : null}
      </div>
    </Modal>
  );
}

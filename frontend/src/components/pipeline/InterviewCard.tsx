import type { ReactNode } from 'react';
import { CalendarDays, Download, ExternalLink, MapPin, Phone, Video } from 'lucide-react';
import toast from 'react-hot-toast';
import { interviewApi } from '@/api/interviewApi';
import type { Interview } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { INTERVIEW_MODE_LABELS, formatLocalDateTime, formatLocalTime } from '@/utils/pipelineFormat';
import { InterviewStatusBadge } from './Badges';

const MODE_ICONS = { ONLINE: Video, ONSITE: MapPin, PHONE: Phone } as const;

interface InterviewCardProps {
  interview: Interview;
  /** Show candidate name (employer view) instead of company (candidate view). */
  employerView?: boolean;
  actions?: ReactNode;
}

/**
 * Interview summary card with mode-specific location, status, optional score/feedback, and .ics download.
 */
export function InterviewCard({ interview, employerView = false, actions }: InterviewCardProps) {
  const ModeIcon = MODE_ICONS[interview.mode];
  const isLink = /^https?:\/\//i.test(interview.locationOrLink);

  const downloadIcs = async () => {
    try {
      await interviewApi.downloadIcs(interview.id);
    } catch (err) {
      toast.error(parseApiError(err, 'The calendar file could not be downloaded.').message);
    }
  };

  return (
    <article className="rounded-xl border border-surface-border bg-white p-4 shadow-card">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="min-w-0">
          <h3 className="truncate text-sm font-bold text-slate-900">{interview.jobTitle}</h3>
          <p className="truncate text-xs text-slate-600">
            {employerView ? `Candidate: ${interview.seekerName}` : interview.companyName}
          </p>
        </div>
        <InterviewStatusBadge status={interview.status} />
      </div>

      <dl className="mt-3 space-y-1.5 text-sm text-slate-700">
        <div className="flex items-center gap-2">
          <CalendarDays className="h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
          <dt className="sr-only">When</dt>
          <dd>
            {formatLocalDateTime(interview.scheduledStart)} – {formatLocalTime(interview.scheduledEnd)}
          </dd>
        </div>
        <div className="flex items-start gap-2">
          <ModeIcon className="mt-0.5 h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
          <dt className="sr-only">{INTERVIEW_MODE_LABELS[interview.mode]}</dt>
          <dd className="min-w-0 break-words">
            {isLink && interview.status === 'SCHEDULED' ? (
              <a
                href={interview.locationOrLink}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1 font-medium text-brand-700 underline-offset-2 hover:underline"
              >
                Join meeting <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
              </a>
            ) : (
              interview.locationOrLink
            )}
          </dd>
        </div>
      </dl>

      {employerView && (interview.score !== null || interview.feedback) && (
        <div className="mt-3 rounded-lg bg-surface-muted px-3 py-2 text-sm">
          {interview.score !== null && <p className="font-semibold text-slate-900">Score: {interview.score}/100</p>}
          {interview.feedback && <p className="text-slate-700">{interview.feedback}</p>}
        </div>
      )}

      <div className="mt-3 flex flex-wrap gap-2">
        {interview.status !== 'CANCELLED' && (
          <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={downloadIcs}>
            <Download className="h-3.5 w-3.5" aria-hidden="true" /> Add to calendar (.ics)
          </button>
        )}
        {actions}
      </div>
    </article>
  );
}

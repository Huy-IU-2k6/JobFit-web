import type { ApplicationStatus, InterviewStatus } from '@/types/pipeline';
import {
  APPLICATION_STATUS_CLASSES,
  APPLICATION_STATUS_LABELS,
  INTERVIEW_STATUS_CLASSES,
  INTERVIEW_STATUS_LABELS,
  matchScoreClasses,
} from '@/utils/pipelineFormat';

const BASE = 'inline-flex items-center whitespace-nowrap rounded-full border px-2.5 py-0.5 text-xs font-semibold';

export function ApplicationStatusBadge({ status }: { status: ApplicationStatus }) {
  return <span className={`${BASE} ${APPLICATION_STATUS_CLASSES[status]}`}>{APPLICATION_STATUS_LABELS[status]}</span>;
}

export function InterviewStatusBadge({ status }: { status: InterviewStatus }) {
  return <span className={`${BASE} ${INTERVIEW_STATUS_CLASSES[status]}`}>{INTERVIEW_STATUS_LABELS[status]}</span>;
}

/**
 * Match score pill (0–100) colored by band, with an accessible label.
 */
export function MatchScoreBadge({ score, size = 'sm' }: { score: number; size?: 'sm' | 'lg' }) {
  const value = Number(score).toFixed(score % 1 === 0 ? 0 : 1);
  const sizing = size === 'lg' ? 'px-3 py-1 text-sm' : 'px-2.5 py-0.5 text-xs';
  return (
    <span
      className={`inline-flex items-center whitespace-nowrap rounded-full border font-bold ${sizing} ${matchScoreClasses(score)}`}
      aria-label={`Match score ${value} out of 100`}
    >
      {value}% match
    </span>
  );
}

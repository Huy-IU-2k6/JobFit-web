import { Check, CircleDot, XCircle } from 'lucide-react';
import { APPLICATION_FLOW, type ApplicationStatus, type TimelineEntry } from '@/types/pipeline';
import { APPLICATION_STATUS_LABELS, formatLocalDateTime } from '@/utils/pipelineFormat';

interface ApplicationTimelineProps {
  status: ApplicationStatus;
  entries: TimelineEntry[];
}

/**
 * Horizontal stepper of the 6-step hiring flow plus a vertical history of every recorded status change.
 * REJECTED / WITHDRAWN end the flow at the step where they happened.
 */
export function ApplicationTimeline({ status, entries }: ApplicationTimelineProps) {
  const ended = status === 'REJECTED' || status === 'WITHDRAWN';
  const reached = new Set(entries.map((e) => e.toStatus).filter(Boolean) as ApplicationStatus[]);
  reached.add(status);
  const lastFlowIndex = APPLICATION_FLOW.reduce((max, step, index) => (reached.has(step) ? index : max), 0);
  const currentIndex = ended ? lastFlowIndex : APPLICATION_FLOW.indexOf(status);

  return (
    <div>
      <ol className="grid grid-cols-3 gap-y-4 sm:grid-cols-6" aria-label="Application progress">
        {APPLICATION_FLOW.map((step, index) => {
          const done = index < currentIndex || (index === currentIndex && step === 'HIRED');
          const current = index === currentIndex && !done;
          return (
            <li key={step} className="flex flex-col items-center text-center">
              <span
                className={`flex h-8 w-8 items-center justify-center rounded-full border-2 ${
                  done
                    ? 'border-accent-600 bg-accent-600 text-white'
                    : current
                      ? ended
                        ? 'border-red-500 bg-red-50 text-red-600'
                        : 'border-brand-700 bg-brand-50 text-brand-700'
                      : 'border-slate-300 bg-white text-slate-400'
                }`}
                aria-current={current ? 'step' : undefined}
              >
                {done ? (
                  <Check className="h-4 w-4" aria-hidden="true" />
                ) : current && ended ? (
                  <XCircle className="h-4 w-4" aria-hidden="true" />
                ) : (
                  <CircleDot className="h-4 w-4" aria-hidden="true" />
                )}
              </span>
              <span className={`mt-1.5 text-[11px] font-semibold leading-tight ${current || done ? 'text-slate-900' : 'text-slate-500'}`}>
                {APPLICATION_STATUS_LABELS[step]}
              </span>
            </li>
          );
        })}
      </ol>
      {ended && (
        <p className="mt-3 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm font-medium text-red-800">
          This application was {status === 'REJECTED' ? 'rejected' : 'withdrawn'} at the {APPLICATION_STATUS_LABELS[APPLICATION_FLOW[lastFlowIndex]]} stage.
        </p>
      )}

      {entries.length > 0 && (
        <ol className="mt-5 space-y-3 border-l-2 border-surface-border pl-4">
          {entries.map((entry, index) => (
            <li key={`${entry.at}-${index}`} className="relative">
              <span className="absolute -left-[21px] top-1.5 h-2.5 w-2.5 rounded-full bg-brand-600" aria-hidden="true" />
              <p className="text-sm font-semibold text-slate-900">
                {entry.action === 'CREATE'
                  ? 'Application submitted'
                  : `${entry.fromStatus ? APPLICATION_STATUS_LABELS[entry.fromStatus] : '—'} → ${
                      entry.toStatus ? APPLICATION_STATUS_LABELS[entry.toStatus] : '—'
                    }`}
              </p>
              <p className="text-xs text-slate-500">{formatLocalDateTime(entry.at)}</p>
              {entry.note && <p className="mt-1 text-sm text-slate-700">“{entry.note}”</p>}
            </li>
          ))}
        </ol>
      )}
    </div>
  );
}

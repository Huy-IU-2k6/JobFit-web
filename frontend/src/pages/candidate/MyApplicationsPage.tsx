import { useCallback, useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Building2, ChevronRight, MapPin, Send } from 'lucide-react';
import { applicationApi } from '@/api/applicationApi';
import { EmptyState } from '@/components/EmptyState';
import { PaginationBar } from '@/components/PaginationBar';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { ApplicationDetailModal } from '@/components/pipeline/ApplicationDetailModal';
import { ApplicationStatusBadge, MatchScoreBadge } from '@/components/pipeline/Badges';
import { useNotifications } from '@/context/NotificationContext';
import type { PageResponse, PageSizeOption } from '@/types';
import type { Application, ApplicationStatus } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { APPLICATION_STATUS_LABELS, formatLocalDate } from '@/utils/pipelineFormat';

const FILTERS: Array<{ value: ApplicationStatus | ''; label: string }> = [
  { value: '', label: 'All' },
  { value: 'SUBMITTED', label: APPLICATION_STATUS_LABELS.SUBMITTED },
  { value: 'REVIEWING', label: APPLICATION_STATUS_LABELS.REVIEWING },
  { value: 'SHORTLISTED', label: APPLICATION_STATUS_LABELS.SHORTLISTED },
  { value: 'INTERVIEW_SCHEDULED', label: 'Interview' },
  { value: 'OFFERED', label: APPLICATION_STATUS_LABELS.OFFERED },
  { value: 'HIRED', label: APPLICATION_STATUS_LABELS.HIRED },
  { value: 'REJECTED', label: APPLICATION_STATUS_LABELS.REJECTED },
  { value: 'WITHDRAWN', label: APPLICATION_STATUS_LABELS.WITHDRAWN },
];

/**
 * "My Applications": status-filtered, paginated list of the seeker's applications with match score
 * snapshots. Opening one shows its timeline, interviews, and the withdraw action. Refreshes live when an
 * SSE notification arrives.
 */
export function MyApplicationsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const [status, setStatus] = useState<ApplicationStatus | ''>('');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState<PageSizeOption>(10);
  const [result, setResult] = useState<PageResponse<Application> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const { liveVersion } = useNotifications();

  const openId = searchParams.get('application') ? Number(searchParams.get('application')) : null;

  const load = useCallback(async () => {
    try {
      setResult(await applicationApi.listMine({ status, page, size }));
      setError(null);
    } catch (err) {
      setError(parseApiError(err, 'Could not load your applications.').message);
    }
  }, [status, page, size]);

  useEffect(() => {
    void load();
  }, [load, liveVersion]);

  const setOpenId = (id: number | null) => {
    const next = new URLSearchParams(searchParams);
    if (id === null) next.delete('application');
    else next.set('application', String(id));
    setSearchParams(next, { replace: true });
  };

  return (
    <div className="space-y-5">
      <header>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">My Applications</h1>
        <p className="mt-1 text-sm text-slate-600">Track every application from submission to offer. Updates arrive in real time.</p>
      </header>

      <div className="-mx-1 flex gap-2 overflow-x-auto px-1 pb-1" role="tablist" aria-label="Filter by status">
        {FILTERS.map((f) => (
          <button
            key={f.value || 'ALL'}
            type="button"
            role="tab"
            aria-selected={status === f.value}
            onClick={() => {
              setStatus(f.value);
              setPage(0);
            }}
            className={`shrink-0 rounded-full border px-3 py-1.5 text-xs font-semibold transition-colors ${
              status === f.value ? 'border-brand-700 bg-brand-700 text-white' : 'border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
            }`}
          >
            {f.label}
          </button>
        ))}
      </div>

      {error && <p role="alert" className="text-sm font-medium text-red-700">{error}</p>}

      {result === null ? (
        <SkeletonLoader variant="cards" rows={3} />
      ) : result.items.length === 0 ? (
        <EmptyState
          title={status ? `No ${APPLICATION_STATUS_LABELS[status].toLowerCase()} applications` : 'No applications yet'}
          description="Browse the Job Board and apply with your default resume in one click."
          icon={<Send className="h-6 w-6" aria-hidden="true" />}
          action={<Link to="/jobs" className="btn-primary">Browse jobs</Link>}
        />
      ) : (
        <>
          <ul className="space-y-3">
            {result.items.map((app) => (
              <li key={app.id}>
                <button
                  type="button"
                  onClick={() => setOpenId(app.id)}
                  className="card flex w-full flex-col gap-3 p-4 text-left transition-shadow hover:shadow-elevated focus:outline-none focus:ring-2 focus:ring-brand-500 sm:flex-row sm:items-center"
                >
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-base font-bold text-slate-900">{app.jobTitle}</p>
                    <p className="mt-0.5 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-600">
                      <span className="inline-flex items-center gap-1"><Building2 className="h-3.5 w-3.5" aria-hidden="true" />{app.companyName}</span>
                      <span className="inline-flex items-center gap-1"><MapPin className="h-3.5 w-3.5" aria-hidden="true" />{app.jobLocation}</span>
                      <span>Applied {formatLocalDate(app.createdAt)}</span>
                    </p>
                  </div>
                  <div className="flex items-center gap-2">
                    <MatchScoreBadge score={app.matchScore} />
                    <ApplicationStatusBadge status={app.status} />
                    <ChevronRight className="hidden h-4 w-4 text-slate-400 sm:block" aria-hidden="true" />
                  </div>
                </button>
              </li>
            ))}
          </ul>
          <PaginationBar
            page={result.page}
            size={size}
            totalElements={result.totalElements}
            totalPages={result.totalPages}
            from={result.from}
            to={result.to}
            onPageChange={setPage}
            onSizeChange={(next) => {
              setSize(next);
              setPage(0);
            }}
          />
        </>
      )}

      <ApplicationDetailModal applicationId={openId} view="seeker" onClose={() => setOpenId(null)} onChanged={() => void load()} />
    </div>
  );
}

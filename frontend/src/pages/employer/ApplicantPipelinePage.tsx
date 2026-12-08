import { useCallback, useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { CalendarClock, ChevronRight, Users } from 'lucide-react';
import { applicationApi } from '@/api/applicationApi';
import { interviewApi } from '@/api/interviewApi';
import { EmptyState } from '@/components/EmptyState';
import { PaginationBar } from '@/components/PaginationBar';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { ApplicationDetailModal } from '@/components/pipeline/ApplicationDetailModal';
import { ApplicationStatusBadge, MatchScoreBadge } from '@/components/pipeline/Badges';
import { InterviewCard } from '@/components/pipeline/InterviewCard';
import { InterviewOutcomeModal } from '@/components/pipeline/InterviewOutcomeModal';
import { InterviewSchedulerModal } from '@/components/pipeline/InterviewSchedulerModal';
import { useNotifications } from '@/context/NotificationContext';
import type { PageResponse, PageSizeOption } from '@/types';
import type { Application, ApplicationStatus, Interview } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { APPLICATION_STATUS_LABELS, formatLocalDate } from '@/utils/pipelineFormat';

type Tab = 'applicants' | 'interviews';
type Outcome = 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

const STATUS_OPTIONS = Object.keys(APPLICATION_STATUS_LABELS) as ApplicationStatus[];
const SORT_OPTIONS = [
  { value: 'matchScore,desc', label: 'Best match first' },
  { value: 'createdAt,desc', label: 'Newest first' },
  { value: 'createdAt,asc', label: 'Oldest first' },
  { value: 'updatedAt,desc', label: 'Recently updated' },
];

/**
 * Employer Applicant Pipeline: candidates ranked by match score with status/job filters, the state-machine
 * driven review workflow, conflict-checked interview scheduling, and the employer's interview calendar.
 */
export function ApplicantPipelinePage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const tab: Tab = searchParams.get('tab') === 'interviews' ? 'interviews' : 'applicants';
  const jobIdParam = searchParams.get('jobId');
  const jobId = jobIdParam ? Number(jobIdParam) : undefined;
  const openId = searchParams.get('application') ? Number(searchParams.get('application')) : null;

  const [status, setStatus] = useState<ApplicationStatus | ''>('');
  const [sort, setSort] = useState('matchScore,desc');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState<PageSizeOption>(10);
  const [apps, setApps] = useState<PageResponse<Application> | null>(null);
  const [knownJobs, setKnownJobs] = useState<Map<number, string>>(new Map());
  const [ivPage, setIvPage] = useState(0);
  const [ivSize, setIvSize] = useState<PageSizeOption>(10);
  const [interviews, setInterviews] = useState<PageResponse<Interview> | null>(null);
  const [upcomingOnly, setUpcomingOnly] = useState(true);
  const [rescheduling, setRescheduling] = useState<Interview | null>(null);
  const [outcome, setOutcome] = useState<{ interview: Interview; outcome: Outcome } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const { liveVersion } = useNotifications();

  const updateParams = (patch: Record<string, string | null>) => {
    const next = new URLSearchParams(searchParams);
    Object.entries(patch).forEach(([key, value]) => (value === null ? next.delete(key) : next.set(key, value)));
    setSearchParams(next, { replace: true });
  };

  const loadApps = useCallback(async () => {
    try {
      const data = await applicationApi.pipeline({ jobId, status, page, size, sort: [sort] });
      setApps(data);
      setKnownJobs((prev) => {
        const next = new Map(prev);
        data.items.forEach((a) => next.set(a.jobId, a.jobTitle));
        return next;
      });
      setError(null);
    } catch (err) {
      setError(parseApiError(err, 'Could not load applicants.').message);
    }
  }, [jobId, status, page, size, sort]);

  const loadInterviews = useCallback(async () => {
    try {
      setInterviews(
        await interviewApi.listMine({
          upcoming: upcomingOnly,
          status: upcomingOnly ? 'SCHEDULED' : '',
          page: ivPage,
          size: ivSize,
          sort: [upcomingOnly ? 'scheduledStart,asc' : 'scheduledStart,desc'],
        }),
      );
      setError(null);
    } catch (err) {
      setError(parseApiError(err, 'Could not load interviews.').message);
    }
  }, [upcomingOnly, ivPage, ivSize]);

  useEffect(() => {
    if (tab === 'applicants') void loadApps();
    else void loadInterviews();
  }, [tab, loadApps, loadInterviews, liveVersion]);

  const jobOptions = useMemo(() => [...knownJobs.entries()].sort((a, b) => a[1].localeCompare(b[1])), [knownJobs]);

  const refreshAll = () => {
    void loadApps();
    void loadInterviews();
  };

  return (
    <div className="space-y-5">
      <header className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Applicant Pipeline</h1>
          <p className="mt-1 text-sm text-slate-600">Candidates are ranked by weighted match score. New applications appear live.</p>
        </div>
        <div className="inline-flex rounded-lg border border-slate-300 bg-white p-1" role="tablist" aria-label="Pipeline view">
          {([['applicants', 'Applicants', Users], ['interviews', 'Interviews', CalendarClock]] as const).map(([key, label, Icon]) => (
            <button
              key={key}
              type="button"
              role="tab"
              aria-selected={tab === key}
              onClick={() => updateParams({ tab: key === 'applicants' ? null : key })}
              className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-sm font-semibold ${tab === key ? 'bg-brand-700 text-white' : 'text-slate-700 hover:bg-slate-50'}`}
            >
              <Icon className="h-4 w-4" aria-hidden="true" /> {label}
            </button>
          ))}
        </div>
      </header>

      {error && <p role="alert" className="text-sm font-medium text-red-700">{error}</p>}

      {tab === 'applicants' ? (
        <>
          <div className="card grid gap-3 p-4 sm:grid-cols-3">
            <div>
              <label htmlFor="pl-job" className="label-field">Job</label>
              <select
                id="pl-job"
                className="input-field"
                value={jobId ?? ''}
                onChange={(e) => {
                  updateParams({ jobId: e.target.value || null });
                  setPage(0);
                }}
              >
                <option value="">All my jobs</option>
                {jobOptions.map(([id, title]) => (
                  <option key={id} value={id}>{title}</option>
                ))}
                {jobId !== undefined && !knownJobs.has(jobId) && <option value={jobId}>Job #{jobId}</option>}
              </select>
            </div>
            <div>
              <label htmlFor="pl-status" className="label-field">Status</label>
              <select
                id="pl-status"
                className="input-field"
                value={status}
                onChange={(e) => {
                  setStatus(e.target.value as ApplicationStatus | '');
                  setPage(0);
                }}
              >
                <option value="">All statuses</option>
                {STATUS_OPTIONS.map((s) => <option key={s} value={s}>{APPLICATION_STATUS_LABELS[s]}</option>)}
              </select>
            </div>
            <div>
              <label htmlFor="pl-sort" className="label-field">Sort</label>
              <select
                id="pl-sort"
                className="input-field"
                value={sort}
                onChange={(e) => {
                  setSort(e.target.value);
                  setPage(0);
                }}
              >
                {SORT_OPTIONS.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
              </select>
            </div>
          </div>

          {apps === null ? (
            <SkeletonLoader variant="table" rows={5} />
          ) : apps.items.length === 0 ? (
            <EmptyState
              title="No applicants match these filters"
              description="New applications to your open jobs will appear here instantly."
              icon={<Users className="h-6 w-6" aria-hidden="true" />}
            />
          ) : (
            <>
              {/* Desktop / tablet table */}
              <div className="card hidden overflow-x-auto md:block">
                <table className="min-w-full divide-y divide-surface-border text-sm">
                  <thead className="bg-surface-muted text-left text-xs font-semibold uppercase tracking-wide text-slate-500">
                    <tr>
                      <th scope="col" className="px-4 py-3">#</th>
                      <th scope="col" className="px-4 py-3">Candidate</th>
                      <th scope="col" className="px-4 py-3">Job</th>
                      <th scope="col" className="px-4 py-3">Match</th>
                      <th scope="col" className="px-4 py-3">Status</th>
                      <th scope="col" className="px-4 py-3">Applied</th>
                      <th scope="col" className="px-4 py-3"><span className="sr-only">Open</span></th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-surface-border">
                    {apps.items.map((app, index) => (
                      <tr key={app.id} className="cursor-pointer hover:bg-brand-50/50" onClick={() => updateParams({ application: String(app.id) })}>
                        <td className="px-4 py-3 font-semibold text-slate-500">{apps.from + index}</td>
                        <td className="px-4 py-3">
                          <p className="font-semibold text-slate-900">{app.seekerName}</p>
                          <p className="text-xs text-slate-500">{app.seekerEmail}</p>
                        </td>
                        <td className="max-w-[16rem] truncate px-4 py-3 text-slate-700">{app.jobTitle}</td>
                        <td className="px-4 py-3"><MatchScoreBadge score={app.matchScore} /></td>
                        <td className="px-4 py-3"><ApplicationStatusBadge status={app.status} /></td>
                        <td className="whitespace-nowrap px-4 py-3 text-slate-600">{formatLocalDate(app.createdAt)}</td>
                        <td className="px-4 py-3 text-right">
                          <button type="button" className="btn-secondary min-h-[32px] px-3 py-1 text-xs" onClick={(e) => {
                            e.stopPropagation();
                            updateParams({ application: String(app.id) });
                          }}>
                            Review <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              {/* Mobile stacked cards */}
              <ul className="space-y-3 md:hidden">
                {apps.items.map((app) => (
                  <li key={app.id}>
                    <button type="button" onClick={() => updateParams({ application: String(app.id) })} className="card w-full p-4 text-left">
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <p className="truncate font-bold text-slate-900">{app.seekerName}</p>
                          <p className="truncate text-xs text-slate-600">{app.jobTitle}</p>
                        </div>
                        <MatchScoreBadge score={app.matchScore} />
                      </div>
                      <div className="mt-2 flex items-center justify-between">
                        <ApplicationStatusBadge status={app.status} />
                        <span className="text-xs text-slate-500">{formatLocalDate(app.createdAt)}</span>
                      </div>
                    </button>
                  </li>
                ))}
              </ul>

              <PaginationBar
                page={apps.page}
                size={size}
                totalElements={apps.totalElements}
                totalPages={apps.totalPages}
                from={apps.from}
                to={apps.to}
                onPageChange={setPage}
                onSizeChange={(next) => {
                  setSize(next);
                  setPage(0);
                }}
              />
            </>
          )}
        </>
      ) : (
        <>
          <label className="inline-flex items-center gap-2 text-sm font-medium text-slate-700">
            <input type="checkbox" className="h-4 w-4 rounded border-slate-300 text-brand-700" checked={upcomingOnly} onChange={(e) => {
              setUpcomingOnly(e.target.checked);
              setIvPage(0);
            }} />
            Upcoming scheduled interviews only
          </label>
          {interviews === null ? (
            <SkeletonLoader variant="cards" rows={2} />
          ) : interviews.items.length === 0 ? (
            <EmptyState
              title="No interviews"
              description="Shortlist a candidate, then use Schedule interview in their application."
              icon={<CalendarClock className="h-6 w-6" aria-hidden="true" />}
            />
          ) : (
            <>
              <div className="grid gap-4 md:grid-cols-2">
                {interviews.items.map((iv) => (
                  <InterviewCard
                    key={iv.id}
                    interview={iv}
                    employerView
                    actions={
                      iv.status === 'SCHEDULED' ? (
                        <>
                          <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setRescheduling(iv)}>Reschedule</button>
                          <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setOutcome({ interview: iv, outcome: 'COMPLETED' })}>Complete</button>
                          <button type="button" className="min-h-[36px] rounded-lg px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-50" onClick={() => setOutcome({ interview: iv, outcome: 'CANCELLED' })}>Cancel</button>
                        </>
                      ) : (
                        <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => updateParams({ tab: null, application: String(iv.applicationId) })}>Open application</button>
                      )
                    }
                  />
                ))}
              </div>
              <PaginationBar
                page={interviews.page}
                size={ivSize}
                totalElements={interviews.totalElements}
                totalPages={interviews.totalPages}
                from={interviews.from}
                to={interviews.to}
                onPageChange={setIvPage}
                onSizeChange={(next) => {
                  setIvSize(next);
                  setIvPage(0);
                }}
              />
            </>
          )}
        </>
      )}

      <ApplicationDetailModal applicationId={openId} view="employer" onClose={() => updateParams({ application: null })} onChanged={refreshAll} />
      <InterviewSchedulerModal
        open={rescheduling !== null}
        applicationId={rescheduling?.applicationId ?? 0}
        candidateName={rescheduling?.seekerName ?? ''}
        jobTitle={rescheduling?.jobTitle ?? ''}
        interview={rescheduling}
        onClose={() => setRescheduling(null)}
        onSaved={refreshAll}
      />
      <InterviewOutcomeModal
        interview={outcome?.interview ?? null}
        outcome={outcome?.outcome ?? 'COMPLETED'}
        onClose={() => setOutcome(null)}
        onSaved={refreshAll}
      />
    </div>
  );
}

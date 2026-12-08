import { useCallback, useEffect, useState } from 'react';
import { CalendarClock } from 'lucide-react';
import { interviewApi } from '@/api/interviewApi';
import { EmptyState } from '@/components/EmptyState';
import { PaginationBar } from '@/components/PaginationBar';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { InterviewCard } from '@/components/pipeline/InterviewCard';
import { useNotifications } from '@/context/NotificationContext';
import type { PageResponse, PageSizeOption } from '@/types';
import type { Interview } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';

type View = 'upcoming' | 'all';

/**
 * "My Interviews": upcoming (default) or full history of the candidate's interviews with meeting
 * details and one-click .ics calendar export.
 */
export function MyInterviewsPage() {
  const [view, setView] = useState<View>('upcoming');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState<PageSizeOption>(10);
  const [result, setResult] = useState<PageResponse<Interview> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const { liveVersion } = useNotifications();

  const load = useCallback(async () => {
    try {
      setResult(
        await interviewApi.listMine({
          upcoming: view === 'upcoming',
          status: view === 'upcoming' ? 'SCHEDULED' : '',
          page,
          size,
          sort: view === 'upcoming' ? ['scheduledStart,asc'] : ['scheduledStart,desc'],
        }),
      );
      setError(null);
    } catch (err) {
      setError(parseApiError(err, 'Could not load your interviews.').message);
    }
  }, [view, page, size]);

  useEffect(() => {
    void load();
  }, [load, liveVersion]);

  return (
    <div className="space-y-5">
      <header className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">My Interviews</h1>
          <p className="mt-1 text-sm text-slate-600">You get a reminder 24 hours before each interview.</p>
        </div>
        <div className="inline-flex rounded-lg border border-slate-300 bg-white p-1" role="tablist" aria-label="Interview view">
          {(['upcoming', 'all'] as View[]).map((v) => (
            <button
              key={v}
              type="button"
              role="tab"
              aria-selected={view === v}
              onClick={() => {
                setView(v);
                setPage(0);
              }}
              className={`rounded-md px-3 py-1.5 text-sm font-semibold ${view === v ? 'bg-brand-700 text-white' : 'text-slate-700 hover:bg-slate-50'}`}
            >
              {v === 'upcoming' ? 'Upcoming' : 'All interviews'}
            </button>
          ))}
        </div>
      </header>

      {error && <p role="alert" className="text-sm font-medium text-red-700">{error}</p>}

      {result === null ? (
        <SkeletonLoader variant="cards" rows={2} />
      ) : result.items.length === 0 ? (
        <EmptyState
          title={view === 'upcoming' ? 'No upcoming interviews' : 'No interviews yet'}
          description="When an employer books an interview, it appears here and you receive a notification."
          icon={<CalendarClock className="h-6 w-6" aria-hidden="true" />}
        />
      ) : (
        <>
          <div className="grid gap-4 md:grid-cols-2">
            {result.items.map((iv) => (
              <InterviewCard key={iv.id} interview={iv} />
            ))}
          </div>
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
    </div>
  );
}

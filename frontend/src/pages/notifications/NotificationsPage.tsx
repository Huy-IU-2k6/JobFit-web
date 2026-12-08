import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Bell, CheckCheck, Wifi, WifiOff } from 'lucide-react';
import toast from 'react-hot-toast';
import { notificationApi } from '@/api/notificationApi';
import { EmptyState } from '@/components/EmptyState';
import { PaginationBar } from '@/components/PaginationBar';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { notificationTarget } from '@/components/pipeline/notificationLinks';
import { useAuth } from '@/context/AuthContext';
import { useNotifications } from '@/context/NotificationContext';
import type { PageResponse, PageSizeOption } from '@/types';
import type { AppNotification } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { formatLocalDateTime, formatRelative } from '@/utils/pipelineFormat';

/**
 * Notification Center: full paginated history with All / Unread filter, read receipts, mark-all-read,
 * click-through navigation, and the live SSE connection status.
 */
export function NotificationsPage() {
  const { user } = useAuth();
  const { unreadCount, streamState, liveVersion, markRead, markAllRead } = useNotifications();
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState<PageSizeOption>(20);
  const [result, setResult] = useState<PageResponse<AppNotification> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const navigate = useNavigate();

  const load = useCallback(async () => {
    try {
      setResult(await notificationApi.list(unreadOnly, page, size));
      setError(null);
    } catch (err) {
      setError(parseApiError(err, 'Could not load notifications.').message);
    }
  }, [unreadOnly, page, size]);

  useEffect(() => {
    void load();
  }, [load, liveVersion]);

  const open = async (n: AppNotification) => {
    if (!n.read) await markRead(n.id).catch(() => undefined);
    navigate(notificationTarget(n, user?.role));
  };

  const readAll = async () => {
    try {
      await markAllRead();
      toast.success('All notifications marked as read.');
      await load();
    } catch (err) {
      toast.error(parseApiError(err).message);
    }
  };

  return (
    <div className="space-y-5">
      <header className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Notifications</h1>
          <p className="mt-1 flex items-center gap-1.5 text-sm text-slate-600">
            {streamState === 'live' ? (
              <><Wifi className="h-4 w-4 text-accent-600" aria-hidden="true" /> Live updates connected</>
            ) : (
              <><WifiOff className="h-4 w-4 text-slate-400" aria-hidden="true" /> Connecting to live updates…</>
            )}
            <span className="text-slate-400">·</span> {unreadCount} unread
          </p>
        </div>
        <div className="flex gap-2">
          <div className="inline-flex rounded-lg border border-slate-300 bg-white p-1" role="tablist" aria-label="Filter notifications">
            {[false, true].map((value) => (
              <button
                key={String(value)}
                type="button"
                role="tab"
                aria-selected={unreadOnly === value}
                onClick={() => {
                  setUnreadOnly(value);
                  setPage(0);
                }}
                className={`rounded-md px-3 py-1.5 text-sm font-semibold ${unreadOnly === value ? 'bg-brand-700 text-white' : 'text-slate-700 hover:bg-slate-50'}`}
              >
                {value ? 'Unread' : 'All'}
              </button>
            ))}
          </div>
          <button type="button" className="btn-secondary" onClick={readAll} disabled={unreadCount === 0}>
            <CheckCheck className="h-4 w-4" aria-hidden="true" /> <span className="hidden sm:inline">Mark all read</span>
          </button>
        </div>
      </header>

      {error && <p role="alert" className="text-sm font-medium text-red-700">{error}</p>}

      {result === null ? (
        <SkeletonLoader variant="table" rows={6} />
      ) : result.items.length === 0 ? (
        <EmptyState
          title={unreadOnly ? "You're all caught up" : 'No notifications yet'}
          description="Application updates, interview invitations and reminders will show up here in real time."
          icon={<Bell className="h-6 w-6" aria-hidden="true" />}
        />
      ) : (
        <>
          <ul className="card divide-y divide-surface-border overflow-hidden">
            {result.items.map((n) => (
              <li key={n.id}>
                <button
                  type="button"
                  onClick={() => void open(n)}
                  className={`flex w-full gap-3 px-4 py-3.5 text-left transition-colors hover:bg-surface-muted focus:outline-none focus:ring-2 focus:ring-inset focus:ring-brand-500 ${n.read ? '' : 'bg-brand-50/60'}`}
                >
                  <span className={`mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full ${n.read ? 'bg-slate-200' : 'bg-brand-600'}`} aria-label={n.read ? 'Read' : 'Unread'} />
                  <span className="min-w-0 flex-1">
                    <span className="flex flex-wrap items-baseline justify-between gap-x-3">
                      <span className={`text-sm ${n.read ? 'font-medium text-slate-800' : 'font-bold text-slate-900'}`}>{n.title}</span>
                      <time className="text-xs text-slate-500" dateTime={n.createdAt} title={formatLocalDateTime(n.createdAt)}>
                        {formatRelative(n.createdAt)}
                      </time>
                    </span>
                    <span className="mt-0.5 block text-sm text-slate-600">{n.message}</span>
                  </span>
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
    </div>
  );
}

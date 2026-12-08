import { useEffect, useRef, useState } from 'react';
import { Bell, CheckCheck } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '@/context/AuthContext';
import { useNotifications } from '@/context/NotificationContext';
import type { AppNotification } from '@/types/pipeline';
import { formatRelative } from '@/utils/pipelineFormat';
import { notificationTarget } from './notificationLinks';

/**
 * Header bell with live unread badge (SSE), a dropdown of the 10 latest notifications, mark-all-read,
 * and click-through navigation. A small dot shows whether the live stream is connected.
 */
export function NotificationBell() {
  const { user } = useAuth();
  const { unreadCount, recent, streamState, markRead, markAllRead } = useNotifications();
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);
  const navigate = useNavigate();

  useEffect(() => {
    if (!open) return undefined;
    const onPointer = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) setOpen(false);
    };
    const onKey = (event: KeyboardEvent) => event.key === 'Escape' && setOpen(false);
    document.addEventListener('mousedown', onPointer);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onPointer);
      document.removeEventListener('keydown', onKey);
    };
  }, [open]);

  const openNotification = async (notification: AppNotification) => {
    setOpen(false);
    if (!notification.read) await markRead(notification.id).catch(() => undefined);
    navigate(notificationTarget(notification, user?.role));
  };

  const badge = unreadCount > 99 ? '99+' : String(unreadCount);

  return (
    <div className="relative" ref={containerRef}>
      <button
        type="button"
        onClick={() => setOpen((prev) => !prev)}
        aria-label={`Notifications, ${unreadCount} unread`}
        aria-expanded={open}
        aria-haspopup="true"
        className="relative inline-flex h-10 w-10 items-center justify-center rounded-lg text-white transition-colors hover:bg-brand-800 focus:outline-none focus:ring-2 focus:ring-white"
      >
        <Bell className="h-5 w-5" aria-hidden="true" />
        {unreadCount > 0 && (
          <span className="absolute -right-0.5 -top-0.5 flex h-5 min-w-[20px] items-center justify-center rounded-full bg-red-600 px-1 text-[11px] font-bold leading-none text-white ring-2 ring-brand-700">
            {badge}
          </span>
        )}
        <span
          className={`absolute bottom-1.5 right-1.5 h-2 w-2 rounded-full ring-2 ring-brand-700 ${streamState === 'live' ? 'bg-accent-500' : 'bg-slate-400'}`}
          title={streamState === 'live' ? 'Live updates connected' : 'Reconnecting to live updates'}
          aria-hidden="true"
        />
      </button>

      {open && (
        <div className="absolute right-0 z-40 mt-2 w-[min(22rem,calc(100vw-2rem))] overflow-hidden rounded-xl border border-surface-border bg-white text-slate-900 shadow-elevated">
          <div className="flex items-center justify-between border-b border-surface-border px-4 py-3">
            <p className="text-sm font-bold">Notifications</p>
            <button
              type="button"
              onClick={() => void markAllRead()}
              disabled={unreadCount === 0}
              className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs font-semibold text-brand-700 hover:bg-brand-50 disabled:text-slate-400 disabled:hover:bg-transparent"
            >
              <CheckCheck className="h-3.5 w-3.5" aria-hidden="true" /> Mark all read
            </button>
          </div>
          <ul className="max-h-96 divide-y divide-surface-border overflow-y-auto">
            {recent.length === 0 ? (
              <li className="px-4 py-6 text-center text-sm text-slate-500">You're all caught up.</li>
            ) : (
              recent.map((n) => (
                <li key={n.id}>
                  <button
                    type="button"
                    onClick={() => void openNotification(n)}
                    className={`flex w-full gap-3 px-4 py-3 text-left transition-colors hover:bg-surface-muted ${n.read ? '' : 'bg-brand-50/60'}`}
                  >
                    <span className={`mt-1.5 h-2 w-2 shrink-0 rounded-full ${n.read ? 'bg-transparent' : 'bg-brand-600'}`} aria-hidden="true" />
                    <span className="min-w-0">
                      <span className="block truncate text-sm font-semibold">{n.title}</span>
                      <span className="line-clamp-2 block text-xs text-slate-600">{n.message}</span>
                      <span className="mt-0.5 block text-[11px] text-slate-400">{formatRelative(n.createdAt)}</span>
                    </span>
                  </button>
                </li>
              ))
            )}
          </ul>
          <Link to="/notifications" onClick={() => setOpen(false)} className="block border-t border-surface-border px-4 py-2.5 text-center text-sm font-semibold text-brand-700 hover:bg-brand-50">
            View all notifications
          </Link>
        </div>
      )}
    </div>
  );
}

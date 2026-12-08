import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import toast from 'react-hot-toast';
import { notificationApi } from '@/api/notificationApi';
import { tokenStorage } from '@/api/tokenStorage';
import { useAuth } from '@/context/AuthContext';
import type { AppNotification } from '@/types/pipeline';
import { SseParser } from '@/utils/sseParser';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api/v1';
const MAX_RECENT = 10;
const MAX_BACKOFF_MS = 30_000;

export type StreamState = 'idle' | 'connecting' | 'live' | 'reconnecting';

interface NotificationContextValue {
  unreadCount: number;
  recent: AppNotification[];
  streamState: StreamState;
  /** Increments whenever a live notification arrives, so pages can refetch their data. */
  liveVersion: number;
  markRead: (id: number) => Promise<void>;
  markAllRead: () => Promise<void>;
  refresh: () => Promise<void>;
}

const NotificationContext = createContext<NotificationContextValue | undefined>(undefined);

/**
 * Real-time notification provider. Opens the SSE stream with fetch() streaming so the JWT travels
 * in the Authorization header (never in the URL), reconnects with exponential backoff, refreshes an
 * expired access token through the shared Axios client, and exposes the unread badge count.
 */
export function NotificationProvider({ children }: { children: ReactNode }) {
  const { user, isAuthenticated } = useAuth();
  const [unreadCount, setUnreadCount] = useState(0);
  const [recent, setRecent] = useState<AppNotification[]>([]);
  const [streamState, setStreamState] = useState<StreamState>('idle');
  const [liveVersion, setLiveVersion] = useState(0);
  const userId = user?.id ?? null;

  const refresh = useCallback(async () => {
    try {
      const [count, page] = await Promise.all([
        notificationApi.unreadCount(),
        notificationApi.list(false, 0, 10),
      ]);
      setUnreadCount(count);
      setRecent(page.items);
    } catch {
      // The bell simply stays as-is when the API is unreachable.
    }
  }, []);

  const backoffRef = useRef(2_000);

  useEffect(() => {
    if (!isAuthenticated || userId === null) {
      setUnreadCount(0);
      setRecent([]);
      setStreamState('idle');
      return undefined;
    }

    const controller = new AbortController();
    let retryTimer: ReturnType<typeof setTimeout> | undefined;
    let stopped = false;

    const handleNotification = (notification: AppNotification) => {
      setRecent((prev) => [notification, ...prev.filter((n) => n.id !== notification.id)].slice(0, MAX_RECENT));
      setUnreadCount((prev) => prev + 1);
      setLiveVersion((prev) => prev + 1);
      toast(`${notification.title}`, { icon: '🔔', duration: 5000 });
    };

    const scheduleReconnect = () => {
      if (stopped) return;
      setStreamState('reconnecting');
      retryTimer = setTimeout(connect, backoffRef.current);
      backoffRef.current = Math.min(backoffRef.current * 2, MAX_BACKOFF_MS);
    };

    async function connect() {
      if (stopped) return;
      setStreamState((prev) => (prev === 'live' ? prev : 'connecting'));
      try {
        const response = await fetch(`${API_BASE_URL}/notifications/stream`, {
          headers: {
            Accept: 'text/event-stream',
            Authorization: `Bearer ${tokenStorage.getAccessToken() ?? ''}`,
          },
          signal: controller.signal,
          cache: 'no-store',
        });
        if (response.status === 401) {
          // Let the shared Axios client rotate the access token, then reconnect.
          await notificationApi.unreadCount().catch(() => undefined);
          scheduleReconnect();
          return;
        }
        if (!response.ok || !response.body) {
          scheduleReconnect();
          return;
        }

        setStreamState('live');
        backoffRef.current = 2_000;
        const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
        const parser = new SseParser();
        for (;;) {
          const { value, done } = await reader.read();
          if (done) break;
          for (const event of parser.push(value)) {
            if (event.event === 'connected') {
              const payload = JSON.parse(event.data) as { unreadCount: number };
              setUnreadCount(payload.unreadCount);
            } else if (event.event === 'notification') {
              handleNotification(JSON.parse(event.data) as AppNotification);
            }
          }
        }
        scheduleReconnect();
      } catch {
        if (!controller.signal.aborted) {
          scheduleReconnect();
        }
      }
    }

    void refresh();
    void connect();

    return () => {
      stopped = true;
      controller.abort();
      if (retryTimer) clearTimeout(retryTimer);
    };
  }, [isAuthenticated, userId, refresh]);

  const markRead = useCallback(async (id: number) => {
    const target = recent.find((n) => n.id === id);
    await notificationApi.markRead(id);
    setRecent((prev) => prev.map((n) => (n.id === id ? { ...n, read: true } : n)));
    if (!target || !target.read) {
      setUnreadCount((prev) => Math.max(0, prev - 1));
    }
  }, [recent]);

  const markAllRead = useCallback(async () => {
    await notificationApi.markAllRead();
    setRecent((prev) => prev.map((n) => ({ ...n, read: true })));
    setUnreadCount(0);
  }, []);

  const value = useMemo<NotificationContextValue>(
    () => ({ unreadCount, recent, streamState, liveVersion, markRead, markAllRead, refresh }),
    [unreadCount, recent, streamState, liveVersion, markRead, markAllRead, refresh],
  );

  return <NotificationContext.Provider value={value}>{children}</NotificationContext.Provider>;
}

export function useNotifications(): NotificationContextValue {
  const context = useContext(NotificationContext);
  if (!context) {
    throw new Error('useNotifications must be used inside <NotificationProvider>.');
  }
  return context;
}

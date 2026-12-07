import type { UserProfile } from '@/types';

const ACCESS_TOKEN_KEY = 'jobfit_access_token';
const REFRESH_TOKEN_KEY = 'jobfit_refresh_token';
const USER_SNAPSHOT_KEY = 'jobfit_user_snapshot';

type SessionExpiredListener = () => void;
const expiredListeners = new Set<SessionExpiredListener>();

/**
 * Encapsulates browser storage operations for JWT tokens and cached user profile snapshots.
 */
export const tokenStorage = {
  getAccessToken(): string | null {
    return localStorage.getItem(ACCESS_TOKEN_KEY);
  },

  getRefreshToken(): string | null {
    return localStorage.getItem(REFRESH_TOKEN_KEY);
  },

  getUserSnapshot(): UserProfile | null {
    const raw = localStorage.getItem(USER_SNAPSHOT_KEY);
    if (!raw) return null;
    try {
      return JSON.parse(raw) as UserProfile;
    } catch {
      localStorage.removeItem(USER_SNAPSHOT_KEY);
      return null;
    }
  },

  setSession(accessToken: string, refreshToken: string, user?: UserProfile): void {
    localStorage.setItem(ACCESS_TOKEN_KEY, accessToken);
    localStorage.setItem(REFRESH_TOKEN_KEY, refreshToken);
    if (user) {
      localStorage.setItem(USER_SNAPSHOT_KEY, JSON.stringify(user));
    }
  },

  setUserSnapshot(user: UserProfile): void {
    localStorage.setItem(USER_SNAPSHOT_KEY, JSON.stringify(user));
  },

  clear(): void {
    localStorage.removeItem(ACCESS_TOKEN_KEY);
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    localStorage.removeItem(USER_SNAPSHOT_KEY);
  },

  onSessionExpired(listener: SessionExpiredListener): () => void {
    expiredListeners.add(listener);
    return () => {
      expiredListeners.delete(listener);
    };
  },

  notifySessionExpired(): void {
    expiredListeners.forEach((listener) => listener());
  },
};

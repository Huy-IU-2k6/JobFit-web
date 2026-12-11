import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import toast from 'react-hot-toast';
import { authApi } from '@/api/authApi';
import { tokenStorage } from '@/api/tokenStorage';
import type {
  AuthResponse,
  GoogleCompleteRegistrationPayload,
  LoginPayload,
  RegisterPayload,
  Role,
  UserProfile,
} from '@/types';

interface AuthContextValue {
  user: UserProfile | null;
  isAuthenticated: boolean;
  isInitializing: boolean;
  login: (payload: LoginPayload) => Promise<AuthResponse>;
  loginWithGoogle: (idToken: string, role?: Role) => Promise<AuthResponse>;
  completeGoogleRegistration: (payload: GoogleCompleteRegistrationPayload) => Promise<AuthResponse>;
  register: (payload: RegisterPayload) => Promise<AuthResponse>;
  logout: () => Promise<void>;
  refreshProfile: () => Promise<UserProfile | null>;
  updateCurrentUser: (updated: UserProfile) => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

/**
 * Global authentication provider managing stateless JWT sessions, automatic profile
 * hydration, logout revocation, and session-expiration notifications across all 4 RBAC roles.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserProfile | null>(() => tokenStorage.getUserSnapshot());
  const [isInitializing, setIsInitializing] = useState<boolean>(() =>
    Boolean(tokenStorage.getAccessToken() || tokenStorage.getRefreshToken()),
  );
  const expiredNotifiedRef = useRef(false);

  useEffect(() => {
    const unsubscribe = tokenStorage.onSessionExpired(() => {
      setUser(null);
      if (!expiredNotifiedRef.current) {
        expiredNotifiedRef.current = true;
        toast.error('Your session has expired. Please sign in again.');
      }
    });
    return unsubscribe;
  }, []);

  useEffect(() => {
    let active = true;
    const hasTokens = Boolean(tokenStorage.getAccessToken() || tokenStorage.getRefreshToken());
    if (!hasTokens) {
      setIsInitializing(false);
      return;
    }

    authApi
      .getMyProfile()
      .then((profile) => {
        if (!active) return;
        expiredNotifiedRef.current = false;
        tokenStorage.setUserSnapshot(profile);
        setUser(profile);
      })
      .catch(() => {
        if (!active) return;
        tokenStorage.clear();
        setUser(null);
      })
      .finally(() => {
        if (active) setIsInitializing(false);
      });

    return () => {
      active = false;
    };
  }, []);

  const login = useCallback(async (payload: LoginPayload): Promise<AuthResponse> => {
    const authData = await authApi.login(payload);
    expiredNotifiedRef.current = false;
    if (authData.accessToken && authData.refreshToken && authData.user) {
      tokenStorage.setSession(authData.accessToken, authData.refreshToken, authData.user);
      setUser(authData.user);
    }
    return authData;
  }, []);

  const loginWithGoogle = useCallback(async (idToken: string, role?: Role): Promise<AuthResponse> => {
    const authData = await authApi.loginWithGoogle(idToken, role);
    if (!authData.needsRegistration && authData.accessToken && authData.refreshToken && authData.user) {
      expiredNotifiedRef.current = false;
      tokenStorage.setSession(authData.accessToken, authData.refreshToken, authData.user);
      setUser(authData.user);
    }
    return authData;
  }, []);

  const completeGoogleRegistration = useCallback(
    async (payload: GoogleCompleteRegistrationPayload): Promise<AuthResponse> => {
      const authData = await authApi.completeGoogleRegistration(payload);
      expiredNotifiedRef.current = false;
      if (authData.accessToken && authData.refreshToken && authData.user) {
        tokenStorage.setSession(authData.accessToken, authData.refreshToken, authData.user);
        setUser(authData.user);
      }
      return authData;
    },
    [],
  );

  const register = useCallback(async (payload: RegisterPayload): Promise<AuthResponse> => {
    const authData = await authApi.register(payload);
    expiredNotifiedRef.current = false;
    if (authData.accessToken && authData.refreshToken && authData.user) {
      tokenStorage.setSession(authData.accessToken, authData.refreshToken, authData.user);
      setUser(authData.user);
    }
    return authData;
  }, []);

  const logout = useCallback(async (): Promise<void> => {
    const refreshToken = tokenStorage.getRefreshToken();
    try {
      if (tokenStorage.getAccessToken()) {
        await authApi.logout(refreshToken);
      }
    } catch {
      // Proceed with local session cleanup even if server token was already expired or revoked.
    } finally {
      tokenStorage.clear();
      setUser(null);
    }
  }, []);

  const refreshProfile = useCallback(async (): Promise<UserProfile | null> => {
    try {
      const profile = await authApi.getMyProfile();
      tokenStorage.setUserSnapshot(profile);
      setUser(profile);
      return profile;
    } catch {
      return null;
    }
  }, []);

  const updateCurrentUser = useCallback((updated: UserProfile) => {
    tokenStorage.setUserSnapshot(updated);
    setUser(updated);
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      isAuthenticated: Boolean(user),
      isInitializing,
      login,
      loginWithGoogle,
      completeGoogleRegistration,
      register,
      logout,
      refreshProfile,
      updateCurrentUser,
    }),
    [
      user,
      isInitializing,
      login,
      loginWithGoogle,
      completeGoogleRegistration,
      register,
      logout,
      refreshProfile,
      updateCurrentUser,
    ],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

/**
 * Accesses the active authentication context; must be called inside {@link AuthProvider}.
 */
export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used within an AuthProvider.');
  }
  return ctx;
}

import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { refreshSession, setAccessToken, setAuthCallbacks } from '../api/client';
import { authApi } from '../api/endpoints';
import type { AuthResponse, Role, User } from '../api/types';

type AuthState = 'loading' | 'authenticated' | 'anonymous';

interface AuthContextValue {
  user: User | null;
  state: AuthState;
  /** Застосовує відповідь сервера після успішного входу / реєстрації. */
  acceptAuth: (auth: AuthResponse) => void;
  updateUser: (user: User) => void;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [state, setState] = useState<AuthState>('loading');
  const queryClient = useQueryClient();
  // id користувача, чиї дані зараз лежать у кеші запитів
  const cachedFor = useRef<number | null>(null);

  const acceptAuth = useCallback(
    (auth: AuthResponse) => {
      if (auth.status === 'AUTHENTICATED' && auth.accessToken && auth.user) {
        // інший користувач на тому ж пристрої не має бачити закешовані дані попереднього
        if (cachedFor.current !== auth.user.id) queryClient.clear();
        cachedFor.current = auth.user.id;
        setAccessToken(auth.accessToken);
        setUser(auth.user);
        setState('authenticated');
      }
    },
    [queryClient],
  );

  useEffect(() => {
    setAuthCallbacks({
      onExpired: () => {
        setAccessToken(null);
        setUser(null);
        setState('anonymous');
        cachedFor.current = null;
        queryClient.clear();
      },
      onRefreshed: (auth) => {
        if (auth.user) setUser(auth.user);
      },
    });
    // відновлення сесії після перезавантаження сторінки (за HttpOnly refresh-cookie)
    refreshSession().then((auth) => {
      if (auth?.user) {
        cachedFor.current = auth.user.id;
        setUser(auth.user);
        setState('authenticated');
      } else {
        setState('anonymous');
      }
    });
  }, [queryClient]);

  const logout = useCallback(async () => {
    try {
      await authApi.logout();
    } finally {
      setAccessToken(null);
      setUser(null);
      setState('anonymous');
      cachedFor.current = null;
      queryClient.clear();
    }
  }, [queryClient]);

  const value = useMemo<AuthContextValue>(
    () => ({ user, state, acceptAuth, updateUser: setUser, logout }),
    [user, state, acceptAuth, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}

/** Стартова сторінка відповідно до ролі. */
export function homeForRole(role: Role): string {
  switch (role) {
    case 'ADMIN':
      return '/admin';
    case 'HOUSEKEEPER':
      return '/housekeeping';
    default:
      return '/';
  }
}

import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router';
import type { Role } from '../api/types';
import { FullPageSpinner } from '../components/ui';
import { homeForRole, useAuth } from './AuthProvider';

/**
 * Обмеження доступу до маршруту за роллю (рольова модель доступу на клієнті).
 * Справжній контроль виконується на сервері — тут лише керування видимістю інтерфейсу.
 */
export function RequireRole({ roles, children }: { roles?: Role[]; children: ReactNode }) {
  const { user, state } = useAuth();
  const location = useLocation();

  if (state === 'loading') {
    return <FullPageSpinner />;
  }
  if (!user) {
    return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  }
  if (roles && !roles.includes(user.role)) {
    return <Navigate to={homeForRole(user.role)} replace />;
  }
  return <>{children}</>;
}

/** Сторінки входу/реєстрації недоступні вже автентифікованим користувачам. */
export function GuestOnly({ children }: { children: ReactNode }) {
  const { user, state } = useAuth();
  if (state === 'loading') return <FullPageSpinner />;
  if (user) return <Navigate to={homeForRole(user.role)} replace />;
  return <>{children}</>;
}

import { Suspense } from 'react';
import { Link, Outlet, useNavigate } from 'react-router';
import { LogOut } from 'lucide-react';
import { useAuth } from '../auth/AuthProvider';
import { Logo, Spinner } from '../components/ui';

/** Макет мобільного інтерфейсу покоївки. */
export function HousekeepingLayout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  return (
    <div className="hk">
      <header className="hk__bar">
        <Link to={user?.role === 'ADMIN' ? '/admin' : '/housekeeping'} aria-label="На головну">
          <Logo light />
        </Link>
        <div className="hk__user">
          <Link to="/account/profile">{user?.firstName}</Link>
          <button
            type="button"
            className="hk__logout"
            aria-label="Вийти"
            onClick={async () => {
              await logout();
              navigate('/login');
            }}
          >
            <LogOut size={20} />
          </button>
        </div>
      </header>
      <main className="hk__main">
        <Suspense fallback={<Spinner />}>
          <Outlet />
        </Suspense>
      </main>
    </div>
  );
}

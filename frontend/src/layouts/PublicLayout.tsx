import { Suspense, useState } from 'react';
import { Link, NavLink, Outlet, useNavigate } from 'react-router';
import { LayoutDashboard, LogOut, Menu, Sparkles, UserRound, X } from 'lucide-react';
import { useAuth } from '../auth/AuthProvider';
import { Logo, Spinner } from '../components/ui';
import { useHotel } from '../lib/useHotel';

/** Макет публічної частини та особистого кабінету гостя. */
export function PublicLayout() {
  const { user, logout } = useAuth();
  const { data: hotel } = useHotel();
  const navigate = useNavigate();
  const [menuOpen, setMenuOpen] = useState(false);

  const close = () => setMenuOpen(false);

  const handleLogout = async () => {
    close();
    await logout();
    navigate('/');
  };

  return (
    <div className="site">
      <header className="site-header">
        <div className="container site-header__inner">
          <Link to="/" className="site-header__brand" onClick={close} aria-label="На головну">
            <Logo />
          </Link>
          <button
            type="button"
            className="icon-btn site-header__toggle"
            aria-expanded={menuOpen}
            aria-controls="site-nav"
            aria-label={menuOpen ? 'Закрити меню' : 'Відкрити меню'}
            onClick={() => setMenuOpen((v) => !v)}
          >
            {menuOpen ? <X size={22} /> : <Menu size={22} />}
          </button>
          <nav id="site-nav" className={`site-nav ${menuOpen ? 'site-nav--open' : ''}`} aria-label="Основна навігація">
            <NavLink to="/" end onClick={close}>
              Номери
            </NavLink>
            {user?.role === 'GUEST' && (
              <NavLink to="/account/bookings" onClick={close}>
                Мої бронювання
              </NavLink>
            )}
            {user?.role === 'ADMIN' && (
              <NavLink to="/admin" onClick={close}>
                <LayoutDashboard size={16} aria-hidden /> Панель керування
              </NavLink>
            )}
            {user?.role === 'HOUSEKEEPER' && (
              <NavLink to="/housekeeping" onClick={close}>
                <Sparkles size={16} aria-hidden /> Завдання
              </NavLink>
            )}
            {user ? (
              <>
                <NavLink to="/account/profile" onClick={close}>
                  <UserRound size={16} aria-hidden /> {user.firstName}
                </NavLink>
                <button type="button" className="site-nav__button" onClick={handleLogout}>
                  <LogOut size={16} aria-hidden /> Вийти
                </button>
              </>
            ) : (
              <>
                <NavLink to="/login" onClick={close}>
                  Увійти
                </NavLink>
                <Link to="/register" className="btn btn--primary btn--sm" onClick={close}>
                  Зареєструватися
                </Link>
              </>
            )}
          </nav>
        </div>
      </header>

      <main className="site-main">
        <Suspense fallback={<Spinner />}>
          <Outlet />
        </Suspense>
      </main>

      <footer className="site-footer">
        <div className="container site-footer__inner">
          <div>
            <Logo name={hotel?.name} light />
            <p className="site-footer__text">{hotel?.address}</p>
          </div>
          <div className="site-footer__contacts">
            <a href={`tel:${hotel?.phone?.replace(/\s/g, '') ?? ''}`}>{hotel?.phone}</a>
            <a href={`mailto:${hotel?.email ?? ''}`}>{hotel?.email}</a>
          </div>
          <p className="site-footer__text site-footer__small">
            Заселення з {hotel?.checkInTime ?? '14:00'}, виселення до {hotel?.checkOutTime ?? '12:00'}
          </p>
          <a className="site-footer__text site-footer__small site-footer__credits" href="/photo-credits.html">
            Автори фотографій
          </a>
        </div>
      </footer>
    </div>
  );
}

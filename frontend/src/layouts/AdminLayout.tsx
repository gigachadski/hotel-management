import { Suspense, useEffect, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useNavigate } from 'react-router';
import {
  Activity,
  BedDouble,
  CalendarRange,
  ClipboardList,
  ExternalLink,
  LogOut,
  Menu,
  Sparkles,
  Tags,
  UsersRound,
  Wallet,
  X,
} from 'lucide-react';
import { useAuth } from '../auth/AuthProvider';
import { Logo, Spinner } from '../components/ui';

const links = [
  { to: '/admin', label: 'Панель і шахматка', icon: CalendarRange, end: true },
  { to: '/admin/bookings', label: 'Бронювання', icon: ClipboardList },
  { to: '/admin/rooms', label: 'Номери', icon: BedDouble },
  { to: '/admin/categories', label: 'Категорії', icon: Tags },
  { to: '/admin/housekeeping', label: 'Стан номерів', icon: Sparkles },
  { to: '/admin/finance', label: 'Фінанси', icon: Wallet },
  { to: '/admin/users', label: 'Користувачі', icon: UsersRound },
  { to: '/admin/system', label: 'Стан системи', icon: Activity },
];

/** Макет інтерфейсу адміністратора. */
export function AdminLayout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const menuButton = useRef<HTMLButtonElement>(null);
  const closeButton = useRef<HTMLButtonElement>(null);
  const sidebar = useRef<HTMLElement>(null);

  // мобільне меню: фокус переходить у меню й не виходить за його межі (Tab по колу),
  // Esc закриває, після закриття фокус повертається на кнопку
  useEffect(() => {
    if (!open) return;
    const opener = menuButton.current;
    closeButton.current?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpen(false);
        return;
      }
      if (e.key !== 'Tab' || !sidebar.current) return;
      const focusable = sidebar.current.querySelectorAll<HTMLElement>('a[href], button:not([disabled])');
      if (focusable.length === 0) return;
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      const inside = sidebar.current.contains(document.activeElement);
      if (e.shiftKey && (document.activeElement === first || !inside)) {
        e.preventDefault();
        last.focus();
      } else if (!e.shiftKey && (document.activeElement === last || !inside)) {
        e.preventDefault();
        first.focus();
      }
    };
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
      opener?.focus({ preventScroll: true });
    };
  }, [open]);

  return (
    <div className="admin">
      <aside ref={sidebar} id="admin-menu" className={`admin__sidebar ${open ? 'admin__sidebar--open' : ''}`}>
        <div className="admin__brand">
          <Link to="/admin" onClick={() => setOpen(false)}>
            <Logo light />
          </Link>
          <button ref={closeButton} type="button" className="icon-btn admin__close" onClick={() => setOpen(false)} aria-label="Закрити меню">
            <X size={20} />
          </button>
        </div>
        <nav className="admin__nav" aria-label="Розділи панелі керування">
          {links.map(({ to, label, icon: Icon, end }) => (
            <NavLink key={to} to={to} end={end} onClick={() => setOpen(false)}>
              <Icon size={18} aria-hidden />
              {label}
            </NavLink>
          ))}
        </nav>
        <div className="admin__user">
          <Link to="/" className="admin__site-link">
            <ExternalLink size={15} aria-hidden /> Сайт готелю
          </Link>
          <Link to="/account/profile" className="admin__user-name">
            {user?.fullName}
          </Link>
          <button
            type="button"
            className="admin__logout"
            onClick={async () => {
              await logout();
              navigate('/login');
            }}
          >
            <LogOut size={16} aria-hidden /> Вийти
          </button>
        </div>
      </aside>
      {open && <div className="admin__scrim" onClick={() => setOpen(false)} aria-hidden />}
      {/* поки меню відкрите, решта сторінки недоступна для фокусу й читачів екрана */}
      <div className="admin__content" inert={open}>
        <header className="admin__topbar">
          <button
            ref={menuButton}
            type="button"
            className="icon-btn"
            onClick={() => setOpen(true)}
            aria-label="Відкрити меню"
            aria-expanded={open}
            aria-controls="admin-menu"
          >
            <Menu size={22} />
          </button>
          <Logo />
        </header>
        <main className="admin__main">
          <Suspense fallback={<Spinner />}>
            <Outlet />
          </Suspense>
        </main>
      </div>
    </div>
  );
}

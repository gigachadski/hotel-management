import { lazy, Suspense } from 'react';
import { Route, Routes } from 'react-router';
import { GuestOnly, RequireRole } from './auth/RequireRole';
import { PublicLayout } from './layouts/PublicLayout';
import { AdminLayout } from './layouts/AdminLayout';
import { HousekeepingLayout } from './layouts/HousekeepingLayout';
import { HomePage } from './pages/public/HomePage';
import { RoomPage } from './pages/public/RoomPage';
import { LoginPage } from './pages/public/LoginPage';
import { ForgotPasswordPage } from './pages/public/ForgotPasswordPage';
import { NotFoundPage } from './pages/public/NotFoundPage';
import { FullPageSpinner } from './components/ui';

// Форми з валідацією zod / react-hook-form і кабінет гостя — окремими частинами:
// головна сторінка й сторінка номера відкриваються без цього коду.
const RegisterPage = lazy(() => import('./pages/public/RegisterPage').then((m) => ({ default: m.RegisterPage })));
const ResetPasswordPage = lazy(() => import('./pages/public/ResetPasswordPage').then((m) => ({ default: m.ResetPasswordPage })));
const BookRoomPage = lazy(() => import('./pages/guest/BookRoomPage').then((m) => ({ default: m.BookRoomPage })));
const MyBookingsPage = lazy(() => import('./pages/guest/MyBookingsPage').then((m) => ({ default: m.MyBookingsPage })));
const GuestBookingPage = lazy(() => import('./pages/guest/GuestBookingPage').then((m) => ({ default: m.GuestBookingPage })));
const PaymentResultPage = lazy(() => import('./pages/guest/PaymentResultPage').then((m) => ({ default: m.PaymentResultPage })));
const ProfilePage = lazy(() => import('./pages/guest/ProfilePage').then((m) => ({ default: m.ProfilePage })));

// Інтерфейси персоналу завантажуються окремими частинами (code splitting),
// тому гості не завантажують код адміністративної панелі.
const DashboardPage = lazy(() => import('./pages/admin/DashboardPage').then((m) => ({ default: m.DashboardPage })));
const BookingsPage = lazy(() => import('./pages/admin/BookingsPage').then((m) => ({ default: m.BookingsPage })));
const RoomsPage = lazy(() => import('./pages/admin/RoomsPage').then((m) => ({ default: m.RoomsPage })));
const CategoriesPage = lazy(() => import('./pages/admin/CategoriesPage').then((m) => ({ default: m.CategoriesPage })));
const UsersPage = lazy(() => import('./pages/admin/UsersPage').then((m) => ({ default: m.UsersPage })));
const FinancePage = lazy(() => import('./pages/admin/FinancePage').then((m) => ({ default: m.FinancePage })));
const HousekeepingBoardPage = lazy(() =>
  import('./pages/admin/HousekeepingBoardPage').then((m) => ({ default: m.HousekeepingBoardPage })),
);
const SystemPage = lazy(() => import('./pages/admin/SystemPage').then((m) => ({ default: m.SystemPage })));
const TasksPage = lazy(() => import('./pages/housekeeping/TasksPage').then((m) => ({ default: m.TasksPage })));

export function App() {
  return (
    <Suspense fallback={<FullPageSpinner />}>
      <Routes>
        <Route element={<PublicLayout />}>
          <Route index element={<HomePage />} />
          <Route path="rooms/:id" element={<RoomPage />} />
          <Route path="login" element={<GuestOnly><LoginPage /></GuestOnly>} />
          <Route path="register" element={<GuestOnly><RegisterPage /></GuestOnly>} />
          <Route path="forgot-password" element={<ForgotPasswordPage />} />
          <Route path="reset-password" element={<ResetPasswordPage />} />
          <Route path="book/:roomId" element={<RequireRole roles={['GUEST']}><BookRoomPage /></RequireRole>} />
          <Route path="payment/result" element={<RequireRole><PaymentResultPage /></RequireRole>} />
          <Route path="account/bookings" element={<RequireRole roles={['GUEST']}><MyBookingsPage /></RequireRole>} />
          <Route path="account/bookings/:id" element={<RequireRole roles={['GUEST']}><GuestBookingPage /></RequireRole>} />
          <Route path="account/profile" element={<RequireRole><ProfilePage /></RequireRole>} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>

        <Route path="admin" element={<RequireRole roles={['ADMIN']}><AdminLayout /></RequireRole>}>
          <Route index element={<DashboardPage />} />
          <Route path="bookings" element={<BookingsPage />} />
          <Route path="rooms" element={<RoomsPage />} />
          <Route path="categories" element={<CategoriesPage />} />
          <Route path="housekeeping" element={<HousekeepingBoardPage />} />
          <Route path="users" element={<UsersPage />} />
          <Route path="finance" element={<FinancePage />} />
          <Route path="system" element={<SystemPage />} />
        </Route>

        <Route
          path="housekeeping"
          element={<RequireRole roles={['HOUSEKEEPER', 'ADMIN']}><HousekeepingLayout /></RequireRole>}
        >
          <Route index element={<TasksPage />} />
        </Route>
      </Routes>
    </Suspense>
  );
}

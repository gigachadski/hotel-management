import { api } from './client';
import type {
  AuthResponse,
  Booking,
  BookingDetails,
  BookingStatus,
  BusyPeriod,
  Category,
  Chessboard,
  Dashboard,
  FinanceSummary,
  GuestInfo,
  HotelInfo,
  HousekeepingLogEntry,
  HousekeepingStatus,
  HousekeepingTaskList,
  Page,
  PayResponse,
  PaymentMethod,
  PaymentStatusResponse,
  PaymentTxStatus,
  PaymentType,
  QuoteResponse,
  Role,
  Room,
  SearchResponse,
  SessionInfo,
  SystemStatus,
  Transaction,
  User,
} from './types';

const data = <T,>(p: Promise<{ data: T }>) => p.then((r) => r.data);

// ---------- Автентифікація ----------

export interface RegisterPayload {
  email: string;
  password: string;
  firstName: string;
  lastName: string;
  phone: string;
  acceptTerms: boolean;
}

export const authApi = {
  login: (email: string, password: string) => data(api.post<AuthResponse>('/auth/login', { email, password })),
  loginMfa: (mfaToken: string, code: string) => data(api.post<AuthResponse>('/auth/login/mfa', { mfaToken, code })),
  register: (payload: RegisterPayload) => data(api.post<AuthResponse>('/auth/register', payload)),
  logout: () => api.post('/auth/logout'),
  forgotPassword: (email: string) => data(api.post<{ message: string }>('/auth/password/forgot', { email })),
  resetPassword: (token: string, newPassword: string) =>
    data(api.post<{ message: string }>('/auth/password/reset', { token, newPassword })),
};

export const profileApi = {
  get: () => data(api.get<User>('/profile')),
  update: (payload: { firstName: string; lastName: string; phone: string }) => data(api.put<User>('/profile', payload)),
  changePassword: (currentPassword: string, newPassword: string) =>
    data(api.post<{ message: string }>('/profile/password', { currentPassword, newPassword })),
  sessions: () => data(api.get<SessionInfo[]>('/profile/sessions')),
  revokeSession: (id: string) => api.delete(`/profile/sessions/${id}`),
  revokeOthers: () => data(api.post<{ message: string }>('/profile/sessions/revoke-others')),
};

// ---------- Публічні дані ----------

export interface SearchParams {
  checkIn?: string;
  checkOut?: string;
  guests?: number;
  categoryIds?: number[];
  minPrice?: number;
  maxPrice?: number;
  minBeds?: number;
  sort?: string;
}

export const publicApi = {
  hotel: () => data(api.get<HotelInfo>('/hotel/info')),
  categories: () => data(api.get<Category[]>('/categories')),
  search: (params: SearchParams) =>
    data(
      api.get<SearchResponse>('/rooms/search', {
        params: { ...params, categoryIds: params.categoryIds?.length ? params.categoryIds.join(',') : undefined },
      }),
    ),
  room: (id: number) => data(api.get<Room>(`/rooms/${id}`)),
  busy: (id: number) => data(api.get<BusyPeriod[]>(`/rooms/${id}/busy`)),
  quote: (id: number, checkIn: string, checkOut: string, guests: number) =>
    data(api.get<QuoteResponse>(`/rooms/${id}/quote`, { params: { checkIn, checkOut, guests } })),
};

// ---------- Бронювання гостя ----------

export const bookingApi = {
  create: (payload: { roomId: number; checkIn: string; checkOut: string; guests: number; notes?: string }) =>
    data(api.post<Booking>('/bookings', payload)),
  list: () => data(api.get<Booking[]>('/bookings')),
  get: (id: number) => data(api.get<BookingDetails>(`/bookings/${id}`)),
  cancel: (id: number, reason?: string) => data(api.post<Booking>(`/bookings/${id}/cancel`, { reason })),
  pay: (id: number) => data(api.post<PayResponse>(`/bookings/${id}/pay`)),
  paymentStatus: (paymentId: string) => data(api.get<PaymentStatusResponse>(`/payments/${paymentId}`)),
};

// ---------- Адміністратор ----------

export interface RoomPayload {
  number: string;
  name: string;
  categoryId: number;
  floor: number;
  capacity: number;
  beds: number;
  areaSqm: number | null;
  pricePerNight: number;
  description: string;
  amenities: string[];
  active: boolean;
}

export interface BookingSearch {
  search?: string;
  status?: BookingStatus;
  from?: string;
  to?: string;
  roomId?: number;
  refundRequested?: boolean;
  page?: number;
  size?: number;
}

export type StatusAction = 'CONFIRM' | 'CHECK_IN' | 'CHECK_OUT' | 'CANCEL';

export const adminApi = {
  dashboard: () => data(api.get<Dashboard>('/admin/dashboard')),
  chessboard: (from: string, days: number) => data(api.get<Chessboard>('/admin/chessboard', { params: { from, days } })),

  bookings: (params: BookingSearch) => data(api.get<Page<Booking>>('/admin/bookings', { params })),
  booking: (id: number) => data(api.get<BookingDetails>(`/admin/bookings/${id}`)),
  createBooking: (payload: {
    roomId: number;
    checkIn: string;
    checkOut: string;
    guests: number;
    guest: GuestInfo;
    notes?: string;
    confirmed: boolean;
  }) => data(api.post<Booking>('/admin/bookings', payload)),
  updateBooking: (
    id: number,
    payload: { roomId: number; checkIn: string; checkOut: string; guests: number; guest: GuestInfo; notes?: string },
  ) => data(api.put<Booking>(`/admin/bookings/${id}`, payload)),
  bookingAction: (id: number, action: StatusAction, reason?: string) =>
    data(api.post<Booking>(`/admin/bookings/${id}/actions`, { action, reason })),
  recordPayment: (id: number, amount: number, method: PaymentMethod, note?: string) =>
    data(api.post<Booking>(`/admin/bookings/${id}/payments`, { amount, method, note })),
  refund: (id: number, amount: number, method: 'ORIGINAL' | 'CASH', reason?: string) =>
    data(api.post<Booking>(`/admin/bookings/${id}/refunds`, { amount, method, reason })),
  dismissRefund: (id: number, reason?: string) =>
    data(api.post<Booking>(`/admin/bookings/${id}/refund-request/dismiss`, { reason })),

  rooms: () => data(api.get<Room[]>('/admin/rooms')),
  room: (id: number) => data(api.get<Room>(`/admin/rooms/${id}`)),
  createRoom: (payload: RoomPayload) => data(api.post<Room>('/admin/rooms', payload)),
  updateRoom: (id: number, payload: RoomPayload) => data(api.put<Room>(`/admin/rooms/${id}`, payload)),
  deleteRoom: (id: number) => api.delete(`/admin/rooms/${id}`),
  uploadPhotos: (id: number, files: File[]) => {
    const form = new FormData();
    files.forEach((f) => form.append('files', f));
    return data(api.post<Room>(`/admin/rooms/${id}/photos`, form));
  },
  deletePhoto: (roomId: number, photoId: number) => data(api.delete<Room>(`/admin/rooms/${roomId}/photos/${photoId}`)),
  coverPhoto: (roomId: number, photoId: number) =>
    data(api.post<Room>(`/admin/rooms/${roomId}/photos/${photoId}/cover`)),
  setHousekeeping: (roomId: number, status: HousekeepingStatus, note?: string) =>
    data(api.post<Room>(`/admin/rooms/${roomId}/housekeeping`, { status, note })),
  inspect: (roomId: number, approved: boolean, note?: string) =>
    data(api.post<Room>(`/admin/rooms/${roomId}/inspection`, { approved, note })),
  housekeepingLog: (roomId?: number, limit = 50) =>
    data(api.get<HousekeepingLogEntry[]>('/admin/housekeeping/log', { params: { roomId, limit } })),

  categories: () => data(api.get<Category[]>('/admin/categories')),
  createCategory: (payload: { name: string; description: string; sortOrder: number }) =>
    data(api.post<Category>('/admin/categories', payload)),
  updateCategory: (id: number, payload: { name: string; description: string; sortOrder: number }) =>
    data(api.put<Category>(`/admin/categories/${id}`, payload)),
  deleteCategory: (id: number) => api.delete(`/admin/categories/${id}`),

  users: (params: { search?: string; role?: Role; blocked?: boolean; page?: number; size?: number }) =>
    data(api.get<Page<User>>('/admin/users', { params })),
  createUser: (payload: {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
    phone?: string;
    role: Role;
  }) => data(api.post<User>('/admin/users', payload)),
  updateUser: (id: number, payload: { firstName: string; lastName: string; phone?: string }) =>
    data(api.put<User>(`/admin/users/${id}`, payload)),
  changeRole: (id: number, role: Role) => data(api.patch<User>(`/admin/users/${id}/role`, { role })),
  blockUser: (id: number, reason?: string) => data(api.post<User>(`/admin/users/${id}/block`, { reason })),
  unblockUser: (id: number) => data(api.post<User>(`/admin/users/${id}/unblock`)),
  resetMfa: (id: number) => data(api.post<User>(`/admin/users/${id}/reset-mfa`)),
  revokeUserSessions: (id: number) => data(api.post<{ message: string }>(`/admin/users/${id}/revoke-sessions`)),

  transactions: (params: {
    from?: string;
    to?: string;
    type?: PaymentType;
    status?: PaymentTxStatus;
    method?: PaymentMethod;
    page?: number;
    size?: number;
  }) => data(api.get<Page<Transaction>>('/admin/finance/transactions', { params })),
  financeSummary: (from?: string, to?: string) =>
    data(api.get<FinanceSummary>('/admin/finance/summary', { params: { from, to } })),
  refundRequests: () => data(api.get<Booking[]>('/admin/finance/refund-requests')),

  system: () => data(api.get<SystemStatus>('/admin/system')),
  sendTestEmail: () => data(api.post<{ message: string }>('/admin/system/test-email')),
};

// ---------- Господарська служба ----------

export const housekeepingApi = {
  tasks: () => data(api.get<HousekeepingTaskList>('/housekeeping/tasks')),
  start: (roomId: number) => data(api.post<HousekeepingTaskList>(`/housekeeping/rooms/${roomId}/start`)),
  complete: (roomId: number) => data(api.post<HousekeepingTaskList>(`/housekeeping/rooms/${roomId}/complete`)),
};

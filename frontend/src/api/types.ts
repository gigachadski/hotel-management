// Типи даних REST API (відповідають DTO серверної частини)

export type Role = 'GUEST' | 'ADMIN' | 'HOUSEKEEPER';

export interface User {
  id: number;
  email: string;
  firstName: string;
  lastName: string;
  fullName: string;
  phone: string | null;
  role: Role;
  blocked: boolean;
  blockedReason: string | null;
  mfaEnabled: boolean;
  createdAt: string;
}

export type AuthStatus = 'AUTHENTICATED' | 'MFA_REQUIRED' | 'MFA_SETUP_REQUIRED';

export interface AuthResponse {
  status: AuthStatus;
  accessToken: string | null;
  expiresIn: number | null;
  user: User | null;
  mfaToken: string | null;
  totpSecret: string | null;
  otpauthUri: string | null;
}

export interface ApiErrorBody {
  status: number;
  code: string;
  message: string;
  fieldErrors?: Record<string, string> | null;
  requestId?: string;
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface HotelInfo {
  name: string;
  description: string;
  address: string;
  phone: string;
  email: string;
  checkInTime: string;
  checkOutTime: string;
  currency: string;
  touristTaxPerGuestNight: number;
  freeCancellationDays: number;
  lateCancellationRefundPercent: number;
  unpaidHoldMinutes: number;
  maxNights: number;
}

// ---------- Номери ----------

export type HousekeepingStatus = 'CLEAN' | 'DIRTY' | 'IN_PROGRESS' | 'INSPECTION' | 'OUT_OF_ORDER';
export type CleaningType = 'DEPARTURE' | 'STAYOVER';

export interface Category {
  id: number;
  name: string;
  description: string | null;
  sortOrder: number;
}

export interface Photo {
  id: number;
  url: string;
}

export interface Room {
  id: number;
  number: string;
  name: string;
  categoryId: number;
  categoryName: string;
  floor: number;
  capacity: number;
  beds: number;
  areaSqm: number | null;
  pricePerNight: number;
  description: string | null;
  amenities: string[];
  photos: Photo[];
  housekeepingStatus: HousekeepingStatus | null;
  cleaningType: CleaningType | null;
  active: boolean | null;
  occupied: boolean | null;
  housekeepingUpdatedAt: string | null;
}

export interface Quote {
  checkIn: string;
  checkOut: string;
  nights: number;
  guests: number;
  pricePerNight: number;
  accommodationAmount: number;
  taxAmount: number;
  totalAmount: number;
  currency: string;
}

export interface RoomOffer {
  room: Room;
  quote: Quote | null;
}

export interface DateSuggestion {
  checkIn: string;
  checkOut: string;
  availableRooms: number;
}

export interface SearchResponse {
  rooms: RoomOffer[];
  suggestions: DateSuggestion[];
}

export interface QuoteResponse {
  quote: Quote;
  available: boolean;
}

export interface BusyPeriod {
  checkIn: string;
  checkOut: string;
}

// ---------- Бронювання ----------

export type BookingStatus = 'PENDING' | 'CONFIRMED' | 'CHECKED_IN' | 'CHECKED_OUT' | 'CANCELLED';
export type PaymentStatus = 'UNPAID' | 'PARTIALLY_PAID' | 'PAID' | 'PARTIALLY_REFUNDED' | 'REFUNDED';
export type BookingSource = 'ONLINE' | 'ADMIN';

export interface Booking {
  id: number;
  code: string;
  status: BookingStatus;
  paymentStatus: PaymentStatus;
  source: BookingSource;
  roomId: number;
  roomNumber: string;
  roomName: string;
  categoryName: string;
  roomPhotoUrl: string | null;
  guestId: number | null;
  guestFirstName: string;
  guestLastName: string;
  guestEmail: string;
  guestPhone: string | null;
  guestsCount: number;
  checkIn: string;
  checkOut: string;
  nights: number;
  pricePerNight: number;
  accommodationAmount: number;
  taxAmount: number;
  totalAmount: number;
  paidAmount: number;
  refundedAmount: number;
  netPaid: number;
  balanceDue: number;
  refundable: number;
  refundRequested: boolean;
  suggestedRefund: number;
  notes: string | null;
  cancellationReason: string | null;
  holdExpiresAt: string | null;
  checkedInAt: string | null;
  checkedOutAt: string | null;
  cancelledAt: string | null;
  createdAt: string;
  canCancel: boolean;
  canPay: boolean;
}

export type PaymentType = 'PAYMENT' | 'REFUND';
export type PaymentMethod = 'ONLINE' | 'CASH' | 'CARD_TERMINAL';
export type PaymentTxStatus = 'PENDING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED';

export interface PaymentRecord {
  id: string;
  type: PaymentType;
  method: PaymentMethod;
  status: PaymentTxStatus;
  amount: number;
  currency: string;
  provider: string | null;
  transactionId: string | null;
  cardLast4: string | null;
  description: string | null;
  failureReason: string | null;
  createdAt: string;
  completedAt: string | null;
}

export interface BookingEvent {
  type: string;
  message: string;
  actorName: string | null;
  createdAt: string;
}

export interface BookingDetails {
  booking: Booking;
  payments: PaymentRecord[];
  events: BookingEvent[];
}

export interface PayResponse {
  paymentId: string;
  redirectUrl: string;
}

export interface PaymentStatusResponse {
  paymentId: string;
  status: PaymentTxStatus;
  failureReason: string | null;
  amount: number;
  bookingId: number;
  bookingCode: string;
  bookingStatus: BookingStatus;
  bookingPaymentStatus: PaymentStatus;
}

export interface GuestInfo {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
}

// ---------- Адміністрування ----------

export interface ChessRoom {
  id: number;
  number: string;
  name: string;
  categoryName: string;
  floor: number;
  capacity: number;
  housekeepingStatus: HousekeepingStatus;
  occupied: boolean;
  active: boolean;
}

export interface ChessBooking {
  id: number;
  code: string;
  roomId: number;
  checkIn: string;
  checkOut: string;
  status: BookingStatus;
  paymentStatus: PaymentStatus;
  guestName: string;
  guestsCount: number;
  totalAmount: number;
  balanceDue: number;
}

export interface Chessboard {
  from: string;
  to: string;
  today: string;
  rooms: ChessRoom[];
  bookings: ChessBooking[];
}

export interface Dashboard {
  date: string;
  totalRooms: number;
  occupiedRooms: number;
  vacantCleanRooms: number;
  dirtyRooms: number;
  inspectionRooms: number;
  outOfOrderRooms: number;
  occupancyPercent: number;
  inHouseGuests: number;
  arrivals: Booking[];
  departures: Booking[];
  revenueToday: number;
  revenueMonth: number;
  pendingBookings: number;
  refundRequests: number;
}

export interface Transaction {
  id: string;
  type: PaymentType;
  method: PaymentMethod;
  status: PaymentTxStatus;
  amount: number;
  currency: string;
  transactionId: string | null;
  cardLast4: string | null;
  description: string | null;
  failureReason: string | null;
  createdAt: string;
  completedAt: string | null;
  bookingId: number;
  bookingCode: string;
  guestName: string;
  roomNumber: string;
}

export interface FinanceSummary {
  from: string;
  to: string;
  payments: number;
  refunds: number;
  net: number;
  paymentsCount: number;
  refundsCount: number;
  byMethod: Record<PaymentMethod, number>;
  refundRequests: number;
}

export interface SessionInfo {
  id: string;
  userAgent: string | null;
  ipAddress: string | null;
  createdAt: string;
  lastUsedAt: string;
  current: boolean;
}

export interface HousekeepingTask {
  roomId: number;
  number: string;
  name: string;
  categoryName: string;
  floor: number;
  status: HousekeepingStatus;
  cleaningType: CleaningType | null;
  occupied: boolean;
  arrivalToday: boolean;
  guestName: string | null;
  assigneeName: string | null;
  assigneeId: number | null;
  updatedAt: string | null;
}

export interface HousekeepingTaskList {
  date: string;
  tasks: HousekeepingTask[];
  dirty: number;
  inProgress: number;
  inspection: number;
  clean: number;
  inspectionRequired: boolean;
}

export interface HousekeepingLogEntry {
  roomId: number;
  fromStatus: HousekeepingStatus | null;
  toStatus: HousekeepingStatus;
  cleaningType: CleaningType | null;
  actorName: string | null;
  note: string | null;
  createdAt: string;
}

export interface EndpointSnapshot {
  endpoint: string;
  count: number;
  avgMs: number;
  maxMs: number;
  errors: number;
}

export interface SystemStatus {
  status: string;
  serverTime: string;
  uptimeSeconds: number;
  javaVersion: string;
  osName: string;
  processors: number;
  systemLoad: number;
  heapUsedMb: number;
  heapMaxMb: number;
  diskFreeMb: number;
  diskTotalMb: number;
  databaseUp: boolean;
  databaseLatencyMs: number;
  databaseVersion: string;
  mailMode: string;
  /** Остання перевірка SMTP: під час запуску або тестовим листом (connected = null — ще не перевірялось). */
  smtp: { server: string | null; connected: boolean | null; error: string | null; checkedAt: string | null };
  embeddedDatabase: boolean;
  totalRequests: number;
  clientErrors: number;
  serverErrors: number;
  avgResponseMs: number;
  slowestEndpoints: EndpointSnapshot[];
  recentErrors: { timestamp: string; requestId: string; method: string; path: string; exception: string; message: string }[];
}

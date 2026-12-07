import { differenceInCalendarDays, format, parseISO } from 'date-fns';
import { uk } from 'date-fns/locale';
import type {
  BookingStatus,
  CleaningType,
  HousekeepingStatus,
  PaymentMethod,
  PaymentStatus,
  PaymentTxStatus,
  Role,
} from '../api/types';

const moneyFormat = new Intl.NumberFormat('uk-UA', { minimumFractionDigits: 0, maximumFractionDigits: 2 });

/** 1 600 грн */
export function money(value: number | null | undefined): string {
  return `${moneyFormat.format(value ?? 0)} грн`;
}

/** Дата у форматі ISO (yyyy-MM-dd) з локального об'єкта Date. */
export function isoDate(date: Date): string {
  return format(date, 'yyyy-MM-dd');
}

export function todayIso(): string {
  return isoDate(new Date());
}

export function addDaysIso(iso: string, days: number): string {
  const d = parseISO(iso);
  d.setDate(d.getDate() + days);
  return isoDate(d);
}

/** 12 жовтня 2026 */
export function longDate(iso: string): string {
  return format(parseISO(iso), 'd MMMM yyyy', { locale: uk });
}

/** 12 жовт. */
export function shortDate(iso: string): string {
  return format(parseISO(iso), 'd MMM', { locale: uk });
}

/** 12.10.2026 */
export function numericDate(iso: string): string {
  return format(parseISO(iso), 'dd.MM.yyyy');
}

/** 12.10.2026, 14:05 */
export function dateTime(iso: string | null | undefined): string {
  if (!iso) return '—';
  return format(parseISO(iso), 'dd.MM.yyyy, HH:mm');
}

export function stayRange(checkIn: string, checkOut: string): string {
  const a = parseISO(checkIn);
  const b = parseISO(checkOut);
  if (a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth()) {
    return `${format(a, 'd')}–${format(b, 'd MMMM yyyy', { locale: uk })}`;
  }
  return `${format(a, 'd MMM', { locale: uk })} – ${format(b, 'd MMM yyyy', { locale: uk })}`;
}

export function days(n: number): string {
  return `${n} ${plural(n, 'день', 'дні', 'днів')}`;
}

export function nightsBetween(checkIn: string, checkOut: string): number {
  return differenceInCalendarDays(parseISO(checkOut), parseISO(checkIn));
}

/** Відмінювання: 1 ніч, 2 ночі, 5 ночей */
export function plural(n: number, one: string, few: string, many: string): string {
  const mod10 = n % 10;
  const mod100 = n % 100;
  if (mod100 >= 11 && mod100 <= 14) return many;
  if (mod10 === 1) return one;
  if (mod10 >= 2 && mod10 <= 4) return few;
  return many;
}

export const nights = (n: number) => `${n} ${plural(n, 'ніч', 'ночі', 'ночей')}`;
export const guestsLabel = (n: number) => `${n} ${plural(n, 'гість', 'гості', 'гостей')}`;
/** Місткість: до 1 гостя, до 4 гостей */
export const capacityLabel = (n: number) => (n === 1 ? 'до 1 гостя' : `до ${n} гостей`);
export const bedsLabel = (n: number) => `${n} ${plural(n, 'спальне місце', 'спальні місця', 'спальних місць')}`;

// ---------- Назви статусів ----------

export const bookingStatusLabel: Record<BookingStatus, string> = {
  PENDING: 'Очікує оплати',
  CONFIRMED: 'Підтверджено',
  CHECKED_IN: 'Гість заїхав',
  CHECKED_OUT: 'Гість виїхав',
  CANCELLED: 'Скасовано',
};

export const paymentStatusLabel: Record<PaymentStatus, string> = {
  UNPAID: 'Не оплачено',
  PARTIALLY_PAID: 'Частково оплачено',
  PAID: 'Оплачено',
  PARTIALLY_REFUNDED: 'Частково повернено',
  REFUNDED: 'Кошти повернено',
};

export const housekeepingLabel: Record<HousekeepingStatus, string> = {
  CLEAN: 'Чистий',
  DIRTY: 'Брудний',
  IN_PROGRESS: 'Прибирається',
  INSPECTION: 'На перевірці',
  OUT_OF_ORDER: 'Не працює',
};

export const cleaningTypeLabel: Record<CleaningType, string> = {
  DEPARTURE: 'Виїзд',
  STAYOVER: 'Зайнято',
};

export const roleLabel: Record<Role, string> = {
  GUEST: 'Гість',
  ADMIN: 'Адміністратор',
  HOUSEKEEPER: 'Покоївка',
};

export const methodLabel: Record<PaymentMethod, string> = {
  ONLINE: 'Онлайн',
  CASH: 'Готівка',
  CARD_TERMINAL: 'POS-термінал',
};

/** Спосіб оплати всередині речення. */
export const methodInline: Record<PaymentMethod, string> = {
  ONLINE: 'онлайн',
  CASH: 'готівка',
  CARD_TERMINAL: 'POS-термінал',
};

export const txStatusLabel: Record<PaymentTxStatus, string> = {
  PENDING: 'В обробці',
  SUCCEEDED: 'Успішно',
  FAILED: 'Відхилено',
  CANCELLED: 'Анульовано',
};

/** Тон бейджа для статусу (визначає колір). */
export type Tone = 'neutral' | 'pine' | 'blue' | 'ochre' | 'berry' | 'green' | 'grey';

export const bookingStatusTone: Record<BookingStatus, Tone> = {
  PENDING: 'ochre',
  CONFIRMED: 'blue',
  CHECKED_IN: 'pine',
  CHECKED_OUT: 'grey',
  CANCELLED: 'berry',
};

export const paymentStatusTone: Record<PaymentStatus, Tone> = {
  UNPAID: 'berry',
  PARTIALLY_PAID: 'ochre',
  PAID: 'green',
  PARTIALLY_REFUNDED: 'ochre',
  REFUNDED: 'grey',
};

export const housekeepingTone: Record<HousekeepingStatus, Tone> = {
  CLEAN: 'green',
  DIRTY: 'berry',
  IN_PROGRESS: 'ochre',
  INSPECTION: 'blue',
  OUT_OF_ORDER: 'grey',
};

/** Короткий опис браузера/пристрою з User-Agent. */
export function deviceName(ua: string | null): string {
  if (!ua) return 'Невідомий пристрій';
  const browser = /Edg\//.test(ua)
    ? 'Edge'
    : /OPR\//.test(ua)
      ? 'Opera'
      : /Firefox\//.test(ua)
        ? 'Firefox'
        : /Chrome\//.test(ua)
          ? 'Chrome'
          : /Safari\//.test(ua)
            ? 'Safari'
            : /curl/i.test(ua)
              ? 'curl'
              : 'Браузер';
  const os = /Windows/.test(ua)
    ? 'Windows'
    : /Android/.test(ua)
      ? 'Android'
      : /iPhone|iPad/.test(ua)
        ? 'iOS'
        : /Mac OS X/.test(ua)
          ? 'macOS'
          : /Linux/.test(ua)
            ? 'Linux'
            : '';
  return os ? `${browser}, ${os}` : browser;
}

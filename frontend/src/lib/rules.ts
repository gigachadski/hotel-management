/**
 * Правила валідації без залежності від zod: їх використовують компоненти головного бандла
 * (форма входу, перелік вимог до пароля), а схеми zod вантажаться лише разом із формами.
 * Відповідають серверним (ValidationRules.java).
 */

export const EMAIL_RE = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}$/;
export const PHONE_RE = /^\+?[0-9]{10,15}$/;
export const NAME_RE = /^\p{L}[\p{L} '’`-]{0,99}$/u;

export const passwordRules = [
  { id: 'length', label: 'від 8 до 24 символів', test: (v: string) => v.length >= 8 && v.length <= 24 },
  { id: 'letter', label: 'щонайменше одна літера', test: (v: string) => /\p{L}/u.test(v) },
  { id: 'digit', label: 'щонайменше одна цифра', test: (v: string) => /\p{Nd}/u.test(v) },
  { id: 'special', label: 'щонайменше один спецсимвол (!@#$…)', test: (v: string) => /[^\p{L}\p{Nd}\s]/u.test(v) },
  { id: 'spaces', label: 'без пробілів', test: (v: string) => v.length > 0 && !/\s/.test(v) },
];

/** Нормалізація телефону: видаляє пробіли, дужки, дефіси. */
export const normalizePhone = (v: string) => v.replace(/[\s()-]/g, '');

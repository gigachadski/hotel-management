import { z } from 'zod';
import { EMAIL_RE, NAME_RE, PHONE_RE, normalizePhone, passwordRules } from './rules';

/**
 * Схеми zod для форм. Відповідають серверним правилам (ValidationRules.java),
 * тому користувач бачить помилку ще до відправлення форми.
 */

export { EMAIL_RE, NAME_RE, PHONE_RE, normalizePhone, passwordRules };

export const emailSchema = z
  .string()
  .trim()
  .min(1, 'Вкажіть електронну пошту')
  .max(255, 'Електронна пошта задовга')
  .regex(EMAIL_RE, 'Некоректний формат електронної пошти');

export const passwordSchema = z
  .string()
  .min(1, 'Вкажіть пароль')
  .refine((v) => passwordRules.every((r) => r.test(v)), {
    message: 'Пароль не відповідає вимогам',
  });

export const phoneSchema = z
  .string()
  .trim()
  .min(1, 'Вкажіть номер телефону')
  .transform(normalizePhone)
  .refine((v) => PHONE_RE.test(v), 'Номер має містити 10–15 цифр, наприклад +380501234567');

export const optionalPhoneSchema = z
  .string()
  .trim()
  .transform(normalizePhone)
  .refine((v) => v === '' || PHONE_RE.test(v), 'Номер має містити 10–15 цифр, наприклад +380501234567');

export const nameSchema = (label: string) =>
  z
    .string()
    .trim()
    .min(1, `Вкажіть ${label}`)
    .max(100, 'Задовге значення')
    .regex(NAME_RE, 'Допустимі лише літери, пробіл, апостроф та дефіс');

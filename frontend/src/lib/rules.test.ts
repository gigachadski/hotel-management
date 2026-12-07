import { describe, expect, it } from 'vitest';
import { EMAIL_RE, NAME_RE, PHONE_RE, normalizePhone, passwordRules } from './rules';
import { emailSchema, passwordSchema, phoneSchema } from './validation';

const passwordOk = (v: string) => passwordRules.every((r) => r.test(v));

describe('пароль (ТЗ 4.1.2.1.3)', () => {
  it('приймає 8–24 символи з літерою, цифрою та спецсимволом', () => {
    expect(passwordOk('Hotel#2026')).toBe(true);
    expect(passwordOk('Готель#2026')).toBe(true);
    expect(passwordOk('Aa1!aaaa')).toBe(true); // рівно 8
    expect(passwordOk('Aa1!' + 'a'.repeat(20))).toBe(true); // рівно 24
  });

  it('відхиляє порушення кожного з обмежень', () => {
    expect(passwordOk('Aa1!aaa')).toBe(false); // 7 символів
    expect(passwordOk('Aa1!' + 'a'.repeat(21))).toBe(false); // 25 символів
    expect(passwordOk('12345678!')).toBe(false); // без літери
    expect(passwordOk('Password!')).toBe(false); // без цифри
    expect(passwordOk('Password1')).toBe(false); // без спецсимволу
    expect(passwordOk('Pass word1!')).toBe(false); // з пробілом
  });

  it('схема zod узгоджена з переліком вимог', () => {
    for (const v of ['Hotel#2026', 'Aa1!aaa', 'Password1', 'Pass word1!']) {
      expect(passwordSchema.safeParse(v).success).toBe(passwordOk(v));
    }
  });
});

describe('пошта, телефон, ім’я', () => {
  it('формат пошти (ТЗ 4.1.2.1.1)', () => {
    expect(EMAIL_RE.test('olena.petrenko@ukr.net')).toBe(true);
    expect(EMAIL_RE.test('a+tag@mail.example.com')).toBe(true);
    for (const bad of ['olena', 'olena@', '@ukr.net', 'olena@ukr', 'o lena@ukr.net', 'olena@ukr..net']) {
      expect(EMAIL_RE.test(bad)).toBe(false);
    }
    expect(emailSchema.safeParse('olena@ukr').success).toBe(false);
  });

  it('телефон нормалізується й перевіряється', () => {
    expect(normalizePhone('+38 (050) 123-45-67')).toBe('+380501234567');
    expect(PHONE_RE.test('+380501234567')).toBe(true);
    expect(PHONE_RE.test('12345')).toBe(false);
    expect(phoneSchema.safeParse('+38 (050) 123-45-67').success).toBe(true);
  });

  it('ім’я з апострофом і дефісом', () => {
    expect(NAME_RE.test('Мар’яна')).toBe(true);
    expect(NAME_RE.test('Анна-Марія')).toBe(true);
    expect(NAME_RE.test('1Олена')).toBe(false);
  });
});

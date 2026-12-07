import { describe, expect, it } from 'vitest';
import { canOpen } from './redirect';

describe('canOpen — повернення на сторінку після входу', () => {
  it('не дозволяє перенаправлення на сторонні сайти', () => {
    for (const path of ['https://evil.com', '//evil.com', '/\\evil.com', 'evil.com', 'javascript:alert(1)', '']) {
      expect(canOpen('GUEST', path)).toBe(false);
      expect(canOpen('ADMIN', path)).toBe(false);
    }
  });

  it('гість не потрапляє в службові розділи', () => {
    expect(canOpen('GUEST', '/account/bookings/5')).toBe(true);
    expect(canOpen('GUEST', '/rooms/3?checkIn=2027-01-01')).toBe(true);
    expect(canOpen('GUEST', '/admin')).toBe(false);
    expect(canOpen('GUEST', '/housekeeping')).toBe(false);
  });

  it('покоївка бачить лише свої завдання та профіль', () => {
    expect(canOpen('HOUSEKEEPER', '/housekeeping')).toBe(true);
    expect(canOpen('HOUSEKEEPER', '/account/profile')).toBe(true);
    expect(canOpen('HOUSEKEEPER', '/admin/finance')).toBe(false);
    expect(canOpen('HOUSEKEEPER', '/account/bookings')).toBe(false);
  });

  it('адміністратор повертається в панель керування', () => {
    expect(canOpen('ADMIN', '/admin/users')).toBe(true);
    expect(canOpen('ADMIN', '/account/profile')).toBe(true);
    expect(canOpen('ADMIN', '/account/bookings')).toBe(false);
  });
});

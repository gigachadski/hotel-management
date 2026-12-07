import { describe, expect, it } from 'vitest';
import { reachableEnd } from './selection';

describe('reachableEnd — виділення дат на «Шахматці»', () => {
  const busy = new Set([5, 6]);
  const blocked = (i: number) => busy.has(i) || i < 1; // день 0 — минулий, 5–6 — зайняті

  it('протягує до цільової клітинки, якщо шлях вільний', () => {
    expect(reachableEnd(1, 4, blocked)).toBe(4);
  });

  it('зупиняється перед зайнятим днем', () => {
    expect(reachableEnd(2, 9, blocked)).toBe(4);
  });

  it('працює в зворотному напрямку і не заходить у минуле', () => {
    expect(reachableEnd(4, 0, blocked)).toBe(1);
  });

  it('не перескакує через бронювання', () => {
    expect(reachableEnd(7, 3, blocked)).toBe(7);
  });

  it('одна клітинка — це виділення без руху', () => {
    expect(reachableEnd(3, 3, blocked)).toBe(3);
  });
});

import { describe, expect, it } from 'vitest';
import { addDaysIso, days, deviceName, guestsLabel, money, nights, nightsBetween, plural } from './format';

describe('відмінювання числівників', () => {
  it.each([
    [1, 'ніч'], [2, 'ночі'], [4, 'ночі'], [5, 'ночей'], [11, 'ночей'], [12, 'ночей'],
    [14, 'ночей'], [21, 'ніч'], [22, 'ночі'], [25, 'ночей'], [101, 'ніч'], [111, 'ночей'],
  ])('%i → %s', (n, word) => {
    expect(plural(n, 'ніч', 'ночі', 'ночей')).toBe(word);
  });

  it('готові підписи', () => {
    expect(nights(3)).toBe('3 ночі');
    expect(days(1)).toBe('1 день');
    expect(days(5)).toBe('5 днів');
    expect(guestsLabel(2)).toBe('2 гості');
  });
});

describe('суми та дати', () => {
  it('гроші у гривнях з розділювачем тисяч', () => {
    expect(money(1600)).toMatch(/^1\s600 грн$/u);
    expect(money(7160.5)).toMatch(/^7\s160,5 грн$/u);
    expect(money(null)).toBe('0 грн');
  });

  it('кількість ночей і зсув дат з переходом через місяць і рік', () => {
    expect(nightsBetween('2027-01-30', '2027-02-02')).toBe(3);
    expect(addDaysIso('2026-12-31', 1)).toBe('2027-01-01');
    expect(addDaysIso('2027-03-01', -1)).toBe('2027-02-28');
  });
});

describe('назва пристрою в списку сесій', () => {
  it('розпізнає браузер і ОС', () => {
    expect(deviceName('Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36 Edg/130.0'))
      .toContain('Edge');
    expect(deviceName('Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:130.0) Gecko/20100101 Firefox/130.0')).toContain('Firefox');
    expect(deviceName(null)).toBe('Невідомий пристрій');
  });
});

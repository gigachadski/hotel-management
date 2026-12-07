import type { ReactNode } from 'react';
import { useHotel } from '../lib/useHotel';

/** Двоколонковий макет сторінок автентифікації. */
export function AuthShell({ title, subtitle, children }: { title: string; subtitle?: ReactNode; children: ReactNode }) {
  const { data: hotel } = useHotel();
  return (
    <div className="auth">
      <div className="auth__aside" aria-hidden>
        <p className="auth__word">Калина</p>
        <p className="auth__caption">{hotel?.address}</p>
      </div>
      <div className="auth__main">
        <div className="auth__card">
          <h1 className="auth__title">{title}</h1>
          {subtitle && <div className="auth__subtitle">{subtitle}</div>}
          {children}
        </div>
      </div>
    </div>
  );
}

import { forwardRef, useEffect, useId, useRef, type ButtonHTMLAttributes, type ReactNode } from 'react';
import clsx from 'clsx';
import { Check, ChevronLeft, ChevronRight, ImageOff, Loader2, X } from 'lucide-react';
import type { Tone } from '../lib/format';
import { passwordRules } from '../lib/rules';

// ---------- Кнопка ----------

type ButtonVariant = 'primary' | 'accent' | 'secondary' | 'ghost' | 'danger';

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
  size?: 'sm' | 'md' | 'lg';
  loading?: boolean;
  icon?: ReactNode;
  block?: boolean;
}

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(function Button(
  { variant = 'primary', size = 'md', loading, icon, block, className, children, disabled, type = 'button', ...rest },
  ref,
) {
  return (
    <button
      ref={ref}
      type={type}
      className={clsx('btn', `btn--${variant}`, `btn--${size}`, block && 'btn--block', className)}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      {...rest}
    >
      {loading ? <Loader2 className="spin" size={16} aria-hidden /> : icon}
      {children && <span>{children}</span>}
    </button>
  );
});

// ---------- Поле форми ----------

interface FieldProps {
  label: string;
  error?: string;
  hint?: ReactNode;
  children: (props: { id: string; 'aria-invalid': boolean; 'aria-describedby'?: string }) => ReactNode;
  className?: string;
}

/** Обгортка поля з підписом, підказкою та повідомленням про помилку (зв'язані через aria-атрибути). */
export function Field({ label, error, hint, children, className }: FieldProps) {
  const id = useId();
  const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined;
  return (
    <div className={clsx('field', error && 'field--invalid', className)}>
      <label htmlFor={id} className="field__label">
        {label}
      </label>
      {children({ id, 'aria-invalid': Boolean(error), 'aria-describedby': describedBy })}
      {error ? (
        <p id={`${id}-error`} className="field__error">
          {error}
        </p>
      ) : hint ? (
        <p id={`${id}-hint`} className="field__hint">
          {hint}
        </p>
      ) : null}
    </div>
  );
}

// ---------- Бейдж статусу ----------

export function Badge({ tone = 'neutral', children }: { tone?: Tone; children: ReactNode }) {
  return <span className={clsx('badge', `badge--${tone}`)}>{children}</span>;
}

// ---------- Індикатори завантаження та порожні стани ----------

export function Spinner({ label = 'Завантаження…' }: { label?: string }) {
  return (
    <div className="spinner" role="status">
      <Loader2 className="spin" size={22} aria-hidden />
      <span>{label}</span>
    </div>
  );
}

export function FullPageSpinner() {
  return (
    <div className="full-page-center">
      <Spinner />
    </div>
  );
}

export function EmptyState({ title, children, action }: { title: string; children?: ReactNode; action?: ReactNode }) {
  return (
    <div className="empty">
      <p className="empty__title">{title}</p>
      {children && <div className="empty__text">{children}</div>}
      {action && <div className="empty__action">{action}</div>}
    </div>
  );
}

export function ErrorNote({ children }: { children: ReactNode }) {
  return (
    <div className="note note--error" role="alert">
      {children}
    </div>
  );
}

export function InfoNote({ children, tone = 'info' }: { children: ReactNode; tone?: 'info' | 'success' | 'warning' }) {
  return <div className={clsx('note', `note--${tone}`)}>{children}</div>;
}

// ---------- Модальне вікно ----------

interface ModalProps {
  open: boolean;
  title: string;
  onClose: () => void;
  children: ReactNode;
  footer?: ReactNode;
  wide?: boolean;
  side?: boolean;
}

// Safari < 15.4 і Firefox < 98 (мінімальні версії з ТЗ — Safari 14, Firefox 88) не мають showModal()
const nativeDialog = typeof HTMLDialogElement === 'function' && 'showModal' in HTMLDialogElement.prototype;

/**
 * Модальне вікно на основі нативного &lt;dialog&gt; (фокус, Esc і доступність — «з коробки»).
 * У старих браузерах — запасний режим: фіксоване вікно з затемненням, Esc і перенесенням фокуса.
 */
export function Modal({ open, title, onClose, children, footer, wide, side }: ModalProps) {
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  // актуальний onClose для обробника Esc без перевідкриття вікна при кожному рендері батька
  const onCloseRef = useRef(onClose);
  useEffect(() => {
    onCloseRef.current = onClose;
  });

  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    if (nativeDialog) {
      if (open && !dialog.open) dialog.showModal();
      if (!open && dialog.open) dialog.close();
      return;
    }
    if (!open) return;
    const previous = document.activeElement as HTMLElement | null;
    dialog.setAttribute('open', '');
    dialog.focus();
    const onKey = (e: KeyboardEvent) => {
      // Esc закриває лише верхнє вікно
      if (e.key === 'Escape' && dialog.contains(document.activeElement)) {
        e.stopPropagation();
        onCloseRef.current();
      }
    };
    dialog.addEventListener('keydown', onKey);
    return () => {
      dialog.removeEventListener('keydown', onKey);
      dialog.removeAttribute('open');
      previous?.focus();
    };
  }, [open]);

  return (
    // клік по затемненню — лише зручність для миші; з клавіатури вікно закривається Esc або кнопкою «Закрити»
    // eslint-disable-next-line jsx-a11y/click-events-have-key-events, jsx-a11y/no-noninteractive-element-interactions
    <dialog
      ref={ref}
      className={clsx('modal', wide && 'modal--wide', side && 'modal--side', !nativeDialog && 'modal--fallback')}
      tabIndex={nativeDialog ? undefined : -1}
      aria-modal={nativeDialog ? undefined : true}
      role={nativeDialog ? undefined : 'dialog'}
      aria-labelledby={titleId}
      // React пропускає close/cancel вкладеного діалогу вгору по дереву компонентів,
      // тому реагуємо лише на події саме цього <dialog>, інакше закривалась би батьківська модалка
      onClose={(e) => {
        if (e.target === ref.current) onClose();
      }}
      onCancel={(e) => {
        if (e.target !== ref.current) return;
        e.preventDefault();
        onClose();
      }}
      onClick={(e) => {
        if (e.target === ref.current) onClose();
      }}
    >
      {open && (
        <div className="modal__panel">
          <header className="modal__header">
            <h2 id={titleId} className="modal__title">
              {title}
            </h2>
            <button type="button" className="icon-btn" onClick={onClose} aria-label="Закрити">
              <X size={20} />
            </button>
          </header>
          <div className="modal__body">{children}</div>
          {footer && <footer className="modal__footer">{footer}</footer>}
        </div>
      )}
    </dialog>
  );
}

interface ConfirmProps {
  open: boolean;
  title: string;
  text: ReactNode;
  confirmLabel: string;
  cancelLabel?: string;
  danger?: boolean;
  loading?: boolean;
  onConfirm: () => void;
  onClose: () => void;
  children?: ReactNode;
}

export function ConfirmDialog({ open, title, text, confirmLabel, cancelLabel = 'Скасувати', danger, loading, onConfirm, onClose, children }: ConfirmProps) {
  return (
    <Modal
      open={open}
      title={title}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            {cancelLabel}
          </Button>
          <Button variant={danger ? 'danger' : 'primary'} loading={loading} onClick={onConfirm}>
            {confirmLabel}
          </Button>
        </>
      }
    >
      <div className="confirm-text">{text}</div>
      {children}
    </Modal>
  );
}

// ---------- Пагінація ----------

export function Pagination({ page, totalPages, onChange }: { page: number; totalPages: number; onChange: (p: number) => void }) {
  if (totalPages <= 1) return null;
  return (
    <nav className="pagination" aria-label="Сторінки">
      <button type="button" className="icon-btn" disabled={page === 0} onClick={() => onChange(page - 1)} aria-label="Попередня сторінка">
        <ChevronLeft size={18} />
      </button>
      <span>
        Сторінка {page + 1} з {totalPages}
      </span>
      <button
        type="button"
        className="icon-btn"
        disabled={page >= totalPages - 1}
        onClick={() => onChange(page + 1)}
        aria-label="Наступна сторінка"
      >
        <ChevronRight size={18} />
      </button>
    </nav>
  );
}

// ---------- Вимоги до пароля ----------

/** Наочний перелік вимог до пароля, що оновлюється під час введення (ТЗ 4.1.2.1.3). */
export function PasswordChecklist({ value }: { value: string }) {
  return (
    <ul className="pw-rules" aria-label="Вимоги до пароля">
      {passwordRules.map((rule) => {
        const ok = rule.test(value);
        return (
          <li key={rule.id} className={clsx('pw-rules__item', ok && 'pw-rules__item--ok')}>
            <Check size={14} aria-hidden />
            <span>{rule.label}</span>
            <span className="sr-only">{ok ? ' — виконано' : ' — не виконано'}</span>
          </li>
        );
      })}
    </ul>
  );
}

// ---------- Фото номера ----------

export function RoomImage({ src, alt, className }: { src?: string | null; alt: string; className?: string }) {
  if (!src) {
    return (
      <div className={clsx('room-img room-img--empty', className)} role="img" aria-label={alt}>
        <ImageOff size={28} aria-hidden />
      </div>
    );
  }
  return <img className={clsx('room-img', className)} src={src} alt={alt} loading="lazy" />;
}

// ---------- Логотип ----------

export function Logo({ name, light }: { name?: string; light?: boolean }) {
  return (
    <span className={clsx('logo', light && 'logo--light')}>
      <svg viewBox="0 0 32 32" width="30" height="30" aria-hidden>
        <path d="M16 4c3.4 2.3 5 5.2 4.7 8.6C17.1 12.1 14.9 9.6 16 4z" fill="#7FA48E" />
        <circle cx="11" cy="17.5" r="4" fill="#C2364F" />
        <circle cx="20.4" cy="16.8" r="4" fill="#A3203B" />
        <circle cx="15.6" cy="24" r="4" fill="#C2364F" />
      </svg>
      <span className="logo__text">{name ?? 'Калина'}</span>
    </span>
  );
}

// ---------- Сума / рядок опису ----------

export function DefinitionRow({ label, children, strong }: { label: string; children: ReactNode; strong?: boolean }) {
  return (
    <div className={clsx('def-row', strong && 'def-row--strong')}>
      <dt>{label}</dt>
      <dd>{children}</dd>
    </div>
  );
}

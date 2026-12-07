import { useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { authApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import { AuthShell } from '../../components/AuthShell';
import { Button, ErrorNote, Field, InfoNote, PasswordChecklist } from '../../components/ui';
import { passwordRules } from '../../lib/validation';

/**
 * Токен із посилання в листі. Він передається після «#», тож не надсилається на сервер
 * і не потрапляє в журнали проксі; «?token=» підтримується для старих листів.
 */
function readToken(): string {
  const fromHash = new URLSearchParams(window.location.hash.slice(1)).get('token');
  return fromHash ?? new URLSearchParams(window.location.search).get('token') ?? '';
}

/** Встановлення нового пароля за посиланням із листа. */
export function ResetPasswordPage() {
  const [token] = useState(readToken);

  // токен лишається лише в пам'яті сторінки: прибираємо його з адресного рядка та історії браузера
  useEffect(() => {
    if (window.location.hash || window.location.search) {
      window.history.replaceState(window.history.state, '', window.location.pathname);
    }
  }, []);
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [errors, setErrors] = useState<{ password?: string; confirm?: string }>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const errs: typeof errors = {};
    if (!passwordRules.every((r) => r.test(password))) errs.password = 'Пароль не відповідає вимогам';
    if (confirm !== password) errs.confirm = 'Паролі не збігаються';
    setErrors(errs);
    if (Object.keys(errs).length) return;
    setLoading(true);
    setFormError(null);
    try {
      const res = await authApi.resetPassword(token, password);
      setDone(res.message);
    } catch (err) {
      setFormError(errorMessage(err));
    } finally {
      setLoading(false);
    }
  };

  if (!token) {
    return (
      <AuthShell title="Посилання недійсне">
        <p className="muted">Посилання для відновлення пароля неповне. Надішліть запит повторно.</p>
        <Link to="/forgot-password" className="btn btn--primary btn--md">
          Надіслати новий запит
        </Link>
      </AuthShell>
    );
  }

  return (
    <AuthShell title="Новий пароль" subtitle="Після зміни пароля всі активні сесії буде завершено.">
      {done ? (
        <div className="stack">
          <InfoNote tone="success">{done}</InfoNote>
          <Link to="/login" className="btn btn--primary btn--md">
            Увійти
          </Link>
        </div>
      ) : (
        <form className="stack" onSubmit={submit} noValidate>
          {formError && <ErrorNote>{formError}</ErrorNote>}
          <Field label="Новий пароль" error={errors.password}>
            {(p) => (
              <input
                {...p}
                className="input"
                type="password"
                autoComplete="new-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            )}
          </Field>
          <PasswordChecklist value={password} />
          <Field label="Повторіть пароль" error={errors.confirm}>
            {(p) => (
              <input
                {...p}
                className="input"
                type="password"
                autoComplete="new-password"
                value={confirm}
                onChange={(e) => setConfirm(e.target.value)}
              />
            )}
          </Field>
          <Button type="submit" size="lg" block loading={loading}>
            Зберегти пароль
          </Button>
        </form>
      )}
    </AuthShell>
  );
}

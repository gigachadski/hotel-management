import { useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { authApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import { AuthShell } from '../../components/AuthShell';
import { Button, ErrorNote, Field, InfoNote } from '../../components/ui';
import { EMAIL_RE } from '../../lib/rules';

/** Запит на відновлення пароля: посилання надсилається на електронну пошту. */
export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string>();
  const [formError, setFormError] = useState<string | null>(null);
  const [sent, setSent] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (!EMAIL_RE.test(email.trim())) {
      setError('Некоректний формат електронної пошти');
      return;
    }
    setError(undefined);
    setLoading(true);
    setFormError(null);
    try {
      const res = await authApi.forgotPassword(email.trim());
      setSent(res.message);
    } catch (err) {
      setFormError(errorMessage(err));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthShell
      title="Відновлення пароля"
      subtitle="Вкажіть електронну пошту облікового запису — ми надішлемо посилання для встановлення нового пароля."
    >
      {sent ? (
        <div className="stack">
          <InfoNote tone="success">{sent}</InfoNote>
          <p className="muted">Посилання дійсне 30 хвилин. Не бачите листа — перевірте папку «Спам».</p>
          <Link to="/login" className="btn btn--secondary btn--md">
            Повернутися до входу
          </Link>
        </div>
      ) : (
        <form className="stack" onSubmit={submit} noValidate>
          {formError && <ErrorNote>{formError}</ErrorNote>}
          <Field label="Електронна пошта" error={error}>
            {(p) => (
              <input
                {...p}
                className="input"
                type="email"
                autoComplete="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            )}
          </Field>
          <Button type="submit" size="lg" block loading={loading}>
            Надіслати посилання
          </Button>
          <Link to="/login">Згадали пароль? Увійти</Link>
        </form>
      )}
    </AuthShell>
  );
}

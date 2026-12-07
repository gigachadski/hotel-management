import { lazy, Suspense, useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { ShieldCheck } from 'lucide-react';
import { authApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { AuthResponse } from '../../api/types';
import { homeForRole, useAuth } from '../../auth/AuthProvider';
import { canOpen } from '../../auth/redirect';
import { AuthShell } from '../../components/AuthShell';
import { Button, ErrorNote, Field } from '../../components/ui';
import { EMAIL_RE } from '../../lib/rules';

// QR-код потрібен лише адміністратору під час першого налаштування 2FA
const QRCodeSVG = lazy(() => import('qrcode.react').then((m) => ({ default: m.QRCodeSVG })));

type Step = { kind: 'credentials' } | { kind: 'mfa'; token: string } | { kind: 'mfa-setup'; token: string; secret: string; uri: string };

/**
 * Авторизація (UC-05): логін та пароль, а для адміністраторів — другий фактор (TOTP).
 * При першому вході адміністратор налаштовує застосунок-автентифікатор за QR-кодом.
 */
export function LoginPage() {
  const { acceptAuth } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from;

  const [step, setStep] = useState<Step>({ kind: 'credentials' });
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [errors, setErrors] = useState<{ email?: string; password?: string; code?: string }>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const codeInput = useRef<HTMLInputElement>(null);

  // після пароля фокус переходить на поле коду, щоб одразу ввести його з клавіатури
  useEffect(() => {
    if (step.kind !== 'credentials') codeInput.current?.focus();
  }, [step.kind]);

  const finish = (auth: AuthResponse) => {
    acceptAuth(auth);
    const role = auth.user!.role;
    const target = from && canOpen(role, from) ? from : homeForRole(role);
    navigate(target, { replace: true });
  };

  const handleResponse = (auth: AuthResponse) => {
    if (auth.status === 'AUTHENTICATED') {
      finish(auth);
    } else if (auth.status === 'MFA_REQUIRED') {
      setStep({ kind: 'mfa', token: auth.mfaToken! });
      setCode('');
    } else {
      setStep({ kind: 'mfa-setup', token: auth.mfaToken!, secret: auth.totpSecret!, uri: auth.otpauthUri! });
      setCode('');
    }
  };

  const submitCredentials = async (e: FormEvent) => {
    e.preventDefault();
    const errs: typeof errors = {};
    if (!email.trim()) errs.email = 'Вкажіть електронну пошту';
    else if (!EMAIL_RE.test(email.trim())) errs.email = 'Некоректний формат електронної пошти';
    if (!password) errs.password = 'Вкажіть пароль';
    setErrors(errs);
    if (Object.keys(errs).length) return;
    setLoading(true);
    setFormError(null);
    try {
      handleResponse(await authApi.login(email.trim(), password));
    } catch (err) {
      setFormError(errorMessage(err));
      setPassword('');
    } finally {
      setLoading(false);
    }
  };

  const submitCode = async (e: FormEvent) => {
    e.preventDefault();
    if (step.kind === 'credentials') return;
    if (!/^\d{6}$/.test(code)) {
      setErrors({ code: 'Код має складатися з 6 цифр' });
      return;
    }
    setErrors({});
    setLoading(true);
    setFormError(null);
    try {
      handleResponse(await authApi.loginMfa(step.token, code));
    } catch (err) {
      setFormError(errorMessage(err));
      setCode('');
      if ((err as { response?: { data?: { code?: string } } }).response?.data?.code === 'MFA_TOKEN_INVALID') {
        setStep({ kind: 'credentials' });
      }
    } finally {
      setLoading(false);
    }
  };

  if (step.kind !== 'credentials') {
    return (
      <AuthShell
        title={step.kind === 'mfa' ? 'Підтвердження входу' : 'Налаштування двофакторного захисту'}
        subtitle={
          step.kind === 'mfa'
            ? 'Введіть 6-значний код із застосунку-автентифікатора.'
            : 'Обліковий запис адміністратора захищено другим фактором. Відскануйте QR-код у Google Authenticator, Microsoft Authenticator або іншому TOTP-застосунку та введіть код.'
        }
      >
        {step.kind === 'mfa-setup' && (
          <div className="mfa-setup">
            <div className="mfa-setup__qr">
              <Suspense fallback={<div style={{ width: 176, height: 176 }} />}>
                <QRCodeSVG value={step.uri} size={176} marginSize={2} title="QR-код для застосунку-автентифікатора" />
              </Suspense>
            </div>
            <p className="field__hint">Або введіть ключ вручну:</p>
            <code className="mfa-setup__secret">{step.secret.replace(/(.{4})/g, '$1 ').trim()}</code>
          </div>
        )}
        <form className="stack" onSubmit={submitCode} noValidate>
          {formError && <ErrorNote>{formError}</ErrorNote>}
          <Field label="Код підтвердження" error={errors.code}>
            {(p) => (
              <input
                {...p}
                className="input input--code"
                inputMode="numeric"
                autoComplete="one-time-code"
                maxLength={6}
                ref={codeInput}
                value={code}
                onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
              />
            )}
          </Field>
          <Button type="submit" size="lg" block loading={loading} icon={<ShieldCheck size={18} />}>
            Підтвердити
          </Button>
          <button type="button" className="link-btn" onClick={() => setStep({ kind: 'credentials' })}>
            Увійти під іншим обліковим записом
          </button>
        </form>
      </AuthShell>
    );
  }

  return (
    <AuthShell title="Вхід" subtitle={<>Ще немає облікового запису? <Link to="/register" state={location.state}>Зареєструйтеся</Link></>}>
      <form className="stack" onSubmit={submitCredentials} noValidate>
        {formError && <ErrorNote>{formError}</ErrorNote>}
        <Field label="Електронна пошта" error={errors.email}>
          {(p) => (
            <input
              {...p}
              className="input"
              type="email"
              autoComplete="username"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
          )}
        </Field>
        <Field label="Пароль" error={errors.password}>
          {(p) => (
            <input
              {...p}
              className="input"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          )}
        </Field>
        <div className="row row--between">
          <Link to="/forgot-password">Забули пароль?</Link>
        </div>
        <Button type="submit" size="lg" block loading={loading}>
          Увійти
        </Button>
      </form>
    </AuthShell>
  );
}

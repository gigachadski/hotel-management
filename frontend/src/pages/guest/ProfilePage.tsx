import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { LogOut, Monitor, ShieldCheck } from 'lucide-react';
import { profileApi } from '../../api/endpoints';
import { errorMessage, fieldErrors } from '../../api/client';
import { useAuth } from '../../auth/AuthProvider';
import { Badge, Button, ErrorNote, Field, PasswordChecklist, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';
import { dateTime, deviceName, roleLabel } from '../../lib/format';
import { nameSchema, passwordRules, phoneSchema } from '../../lib/validation';

const profileSchema = z.object({
  firstName: nameSchema("ім'я"),
  lastName: nameSchema('прізвище'),
  phone: phoneSchema,
});
type ProfileInput = z.input<typeof profileSchema>;
type ProfileOutput = z.output<typeof profileSchema>;

/** Профіль користувача (ТЗ 4.1.2.3): контактні дані, пароль, сесії на пристроях, вихід. */
export function ProfilePage() {
  const { user, updateUser, logout } = useAuth();
  const navigate = useNavigate();
  const toast = useToast();

  const form = useForm<ProfileInput, unknown, ProfileOutput>({
    resolver: zodResolver(profileSchema),
    defaultValues: { firstName: user?.firstName ?? '', lastName: user?.lastName ?? '', phone: user?.phone ?? '' },
  });

  const save = useMutation({
    mutationFn: (values: ProfileOutput) => profileApi.update(values),
    onSuccess: (u) => {
      updateUser(u);
      form.reset({ firstName: u.firstName, lastName: u.lastName, phone: u.phone ?? '' });
      toast.success('Дані профілю збережено');
    },
    onError: (err) => {
      Object.entries(fieldErrors(err)).forEach(([k, m]) => form.setError(k as keyof ProfileInput, { message: m }));
      toast.error(errorMessage(err));
    },
  });

  if (!user) return null;

  return (
    <div className="container page profile">
      <div className="row row--between">
        <div>
          <h1 className="page-title">{user.fullName}</h1>
          <p className="muted">
            {user.email}, {roleLabel[user.role].toLowerCase()}
          </p>
        </div>
        <Button
          variant="secondary"
          icon={<LogOut size={16} />}
          onClick={async () => {
            await logout();
            navigate('/');
          }}
        >
          Вийти з акаунту
        </Button>
      </div>

      <div className="profile__grid">
        <section className="panel">
          <h2 className="panel__title">Особисті дані</h2>
          <form className="stack" onSubmit={form.handleSubmit((v) => save.mutate(v))} noValidate>
            <div className="form-grid">
              <Field label="Ім'я" error={form.formState.errors.firstName?.message}>
                {(p) => <input {...p} className="input" autoComplete="given-name" {...form.register('firstName')} />}
              </Field>
              <Field label="Прізвище" error={form.formState.errors.lastName?.message}>
                {(p) => <input {...p} className="input" autoComplete="family-name" {...form.register('lastName')} />}
              </Field>
              <Field label="Телефон" error={form.formState.errors.phone?.message} className="span-2">
                {(p) => <input {...p} className="input" type="tel" autoComplete="tel" {...form.register('phone')} />}
              </Field>
              <Field label="Електронна пошта" hint="Використовується як логін, змінити її можна через адміністрацію" className="span-2">
                {(p) => <input {...p} className="input" value={user.email} readOnly disabled />}
              </Field>
            </div>
            <div>
              <Button type="submit" loading={save.isPending} disabled={!form.formState.isDirty}>
                Зберегти зміни
              </Button>
            </div>
          </form>
        </section>

        <PasswordSection />
        <SessionsSection />

        {user.role === 'ADMIN' && (
          <section className="panel">
            <h2 className="panel__title">Двофакторна автентифікація</h2>
            <p className="row">
              <ShieldCheck size={18} className="text-green" aria-hidden />
              {user.mfaEnabled ? 'Увімкнено: вхід підтверджується кодом із застосунку-автентифікатора.' : 'Буде налаштовано під час наступного входу.'}
            </p>
          </section>
        )}
      </div>
    </div>
  );
}

function PasswordSection() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [errors, setErrors] = useState<{ current?: string; next?: string }>({});

  const change = useMutation({
    mutationFn: () => profileApi.changePassword(current, next),
    onSuccess: (res) => {
      toast.success(res.message);
      setCurrent('');
      setNext('');
      queryClient.invalidateQueries({ queryKey: ['sessions'] });
    },
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const errs: typeof errors = {};
    if (!current) errs.current = 'Вкажіть поточний пароль';
    if (!passwordRules.every((r) => r.test(next))) errs.next = 'Пароль не відповідає вимогам';
    setErrors(errs);
    if (!Object.keys(errs).length) change.mutate();
  };

  return (
    <section className="panel">
      <h2 className="panel__title">Зміна пароля</h2>
      <form className="stack" onSubmit={submit} noValidate>
        {change.isError && <ErrorNote>{errorMessage(change.error)}</ErrorNote>}
        <Field label="Поточний пароль" error={errors.current}>
          {(p) => (
            <input {...p} className="input" type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} />
          )}
        </Field>
        <Field label="Новий пароль" error={errors.next}>
          {(p) => (
            <input {...p} className="input" type="password" autoComplete="new-password" value={next} onChange={(e) => setNext(e.target.value)} />
          )}
        </Field>
        <PasswordChecklist value={next} />
        <div>
          <Button type="submit" loading={change.isPending}>
            Змінити пароль
          </Button>
        </div>
      </form>
    </section>
  );
}

function SessionsSection() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const sessions = useQuery({ queryKey: ['sessions'], queryFn: profileApi.sessions });

  const revokeOne = useMutation({
    mutationFn: (id: string) => profileApi.revokeSession(id),
    onSuccess: () => {
      toast.success('Сесію завершено');
      queryClient.invalidateQueries({ queryKey: ['sessions'] });
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  const revokeOthers = useMutation({
    mutationFn: profileApi.revokeOthers,
    onSuccess: (res) => {
      toast.success(res.message);
      queryClient.invalidateQueries({ queryKey: ['sessions'] });
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  const others = sessions.data?.filter((s) => !s.current).length ?? 0;

  return (
    <section className="panel">
      <div className="row row--between">
        <h2 className="panel__title">Активні сесії</h2>
        <Button variant="danger" size="sm" disabled={others === 0} loading={revokeOthers.isPending} onClick={() => revokeOthers.mutate()}>
          Завершити всі інші
        </Button>
      </div>
      {sessions.isPending && <Spinner />}
      {sessions.isError && <ErrorNote>{errorMessage(sessions.error)}</ErrorNote>}
      <ul className="sessions">
        {sessions.data?.map((s) => (
          <li key={s.id} className="sessions__item">
            <Monitor size={20} className="muted" aria-hidden />
            <div className="grow">
              <p>
                {deviceName(s.userAgent)} {s.current && <Badge tone="green">Цей пристрій</Badge>}
              </p>
              <p className="muted small">
                IP {s.ipAddress ?? 'невідома'}, востаннє {dateTime(s.lastUsedAt)}
              </p>
            </div>
            {!s.current && (
              <Button variant="ghost" size="sm" onClick={() => revokeOne.mutate(s.id)}>
                Завершити
              </Button>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}

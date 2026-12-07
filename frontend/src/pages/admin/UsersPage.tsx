import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Ban, KeyRound, LogOut, Plus, Search, ShieldOff, Unlock } from 'lucide-react';
import { adminApi } from '../../api/endpoints';
import { errorMessage, fieldErrors } from '../../api/client';
import type { Role, User } from '../../api/types';
import { useAuth } from '../../auth/AuthProvider';
import { Badge, Button, ConfirmDialog, ErrorNote, Field, Modal, Pagination, PasswordChecklist, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';
import { dateTime, roleLabel } from '../../lib/format';
import { emailSchema, nameSchema, optionalPhoneSchema, passwordSchema } from '../../lib/validation';

/**
 * Керування користувачами: створення облікових записів персоналу, надання / зміна / відкликання ролей,
 * блокування проблемних гостей, скидання 2FA та завершення сесій.
 */
export function UsersPage() {
  const { user: me } = useAuth();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [search, setSearch] = useState('');
  const [term, setTerm] = useState('');
  const [role, setRole] = useState<Role | ''>('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [blocking, setBlocking] = useState<User | null>(null);
  const [reason, setReason] = useState('');
  const [roleChange, setRoleChange] = useState<{ user: User; role: Role } | null>(null);

  const users = useQuery({
    queryKey: ['admin-users', term, role, page],
    queryFn: () => adminApi.users({ search: term || undefined, role: role || undefined, page, size: 20 }),
    placeholderData: (prev) => prev,
  });

  const done = (msg: string) => {
    toast.success(msg);
    queryClient.invalidateQueries({ queryKey: ['admin-users'] });
  };
  const fail = (err: unknown) => toast.error(errorMessage(err));

  const changeRole = useMutation({
    mutationFn: ({ id, r }: { id: number; r: Role }) => adminApi.changeRole(id, r),
    onSuccess: (u) => {
      setRoleChange(null);
      done(`Роль ${u.fullName}: ${roleLabel[u.role].toLowerCase()}`);
    },
    onError: (err) => {
      setRoleChange(null);
      fail(err);
      queryClient.invalidateQueries({ queryKey: ['admin-users'] });
    },
  });
  const block = useMutation({
    mutationFn: () => adminApi.blockUser(blocking!.id, reason.trim() || undefined),
    onSuccess: (u) => {
      setBlocking(null);
      setReason('');
      done(`${u.fullName} заблоковано`);
    },
    onError: fail,
  });
  const unblock = useMutation({ mutationFn: (id: number) => adminApi.unblockUser(id), onSuccess: (u) => done(`${u.fullName} розблоковано`), onError: fail });
  const resetMfa = useMutation({ mutationFn: (id: number) => adminApi.resetMfa(id), onSuccess: () => done('2FA скинуто. Користувач налаштує її під час наступного входу.'), onError: fail });
  const revoke = useMutation({ mutationFn: (id: number) => adminApi.revokeUserSessions(id), onSuccess: (r) => done(r.message), onError: fail });

  return (
    <div className="admin-page">
      <div className="admin-page__head">
        <h1 className="admin-page__title">Користувачі та персонал</h1>
        <Button variant="accent" icon={<Plus size={16} />} onClick={() => setCreating(true)}>
          Створити обліковий запис
        </Button>
      </div>

      <form
        className="toolbar"
        onSubmit={(e) => {
          e.preventDefault();
          setTerm(search.trim());
          setPage(0);
        }}
      >
        <div className="toolbar__search">
          <Search size={16} aria-hidden />
          <input className="input" placeholder="Ім'я, email або телефон" aria-label="Пошук користувачів" value={search} onChange={(e) => setSearch(e.target.value)} />
        </div>
        <select className="select" aria-label="Роль" value={role} onChange={(e) => { setRole(e.target.value as Role | ''); setPage(0); }}>
          <option value="">Усі ролі</option>
          {(Object.keys(roleLabel) as Role[]).map((r) => (
            <option key={r} value={r}>
              {roleLabel[r]}
            </option>
          ))}
        </select>
        <Button type="submit" variant="secondary">
          Знайти
        </Button>
      </form>

      {users.isPending && <Spinner />}
      {users.isError && <ErrorNote>{errorMessage(users.error)}</ErrorNote>}
      {users.data && (
        <>
          <div className="table-wrap">
            <table className="table table--stack">
              <thead>
                <tr>
                  <th>Користувач</th>
                  <th>Телефон</th>
                  <th>Роль</th>
                  <th>Стан</th>
                  <th>Зареєстровано</th>
                  <th aria-label="Дії" />
                </tr>
              </thead>
              <tbody>
                {users.data.items.map((u) => {
                  const self = u.id === me?.id;
                  return (
                    <tr key={u.id}>
                      <td data-label="Користувач">
                        {u.fullName} {self && <Badge tone="green">Це ви</Badge>}
                        <div className="muted small">{u.email}</div>
                      </td>
                      <td data-label="Телефон" className="num">{u.phone ?? '—'}</td>
                      <td data-label="Роль">
                        <select
                          className="select select--sm"
                          aria-label={`Роль ${u.fullName}`}
                          value={u.role}
                          disabled={self || changeRole.isPending}
                          onChange={(e) => setRoleChange({ user: u, role: e.target.value as Role })}
                        >
                          {(Object.keys(roleLabel) as Role[]).map((r) => (
                            <option key={r} value={r}>
                              {roleLabel[r]}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td data-label="Стан">
                        {u.blocked ? (
                          <Badge tone="berry">Заблоковано</Badge>
                        ) : (
                          <Badge tone="green">Активний</Badge>
                        )}
                        {u.role === 'ADMIN' && u.mfaEnabled && <div className="muted small">2FA увімкнено</div>}
                        {u.blockedReason && <div className="muted small">{u.blockedReason}</div>}
                      </td>
                      <td data-label="Зареєстровано" className="small">{dateTime(u.createdAt)}</td>
                      <td data-label="" className="right">
                        <div className="row" style={{ justifyContent: 'flex-end', gap: 2 }}>
                          {u.blocked ? (
                            <button type="button" className="icon-btn" title="Розблокувати" aria-label={`Розблокувати ${u.fullName}`} onClick={() => unblock.mutate(u.id)}>
                              <Unlock size={16} />
                            </button>
                          ) : (
                            <button type="button" className="icon-btn" title="Заблокувати" aria-label={`Заблокувати ${u.fullName}`} disabled={self} onClick={() => setBlocking(u)}>
                              <Ban size={16} />
                            </button>
                          )}
                          {u.role === 'ADMIN' && u.mfaEnabled && !self && (
                            <button type="button" className="icon-btn" title="Скинути 2FA" aria-label={`Скинути 2FA для ${u.fullName}`} onClick={() => resetMfa.mutate(u.id)}>
                              <ShieldOff size={16} />
                            </button>
                          )}
                          <button type="button" className="icon-btn" title="Завершити всі сесії" aria-label={`Завершити сесії ${u.fullName}`} disabled={self} onClick={() => revoke.mutate(u.id)}>
                            <LogOut size={16} />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <Pagination page={users.data.page} totalPages={users.data.totalPages} onChange={setPage} />
        </>
      )}

      <CreateUserModal open={creating} onClose={() => setCreating(false)} />
      <ConfirmDialog
        open={roleChange != null}
        title={`Змінити роль ${roleChange?.user.fullName ?? ''}?`}
        text={
          roleChange
            ? `${roleLabel[roleChange.user.role]} → ${roleLabel[roleChange.role]}. ${
                roleChange.role === 'ADMIN'
                  ? 'Користувач отримає повний доступ до панелі керування, бронювань, фінансів і облікових записів.'
                  : ''
              } Усі сесії користувача буде завершено, нова роль діятиме після наступного входу.`
            : ''
        }
        confirmLabel="Змінити роль"
        cancelLabel="Не змінювати"
        danger={roleChange?.role === 'ADMIN'}
        loading={changeRole.isPending}
        onClose={() => setRoleChange(null)}
        onConfirm={() => roleChange && changeRole.mutate({ id: roleChange.user.id, r: roleChange.role })}
      />
      <ConfirmDialog
        open={blocking != null}
        title={`Заблокувати ${blocking?.fullName ?? ''}?`}
        text="Користувач не зможе увійти в систему, а його активні сесії буде завершено."
        confirmLabel="Заблокувати"
        danger
        loading={block.isPending}
        onClose={() => {
          setBlocking(null);
          setReason('');
        }}
        onConfirm={() => block.mutate()}
      >
        <Field label="Причина (бачитиме користувач)">
          {(p) => <input {...p} className="input" maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />}
        </Field>
      </ConfirmDialog>
    </div>
  );
}

const createSchema = z.object({
  firstName: nameSchema("ім'я"),
  lastName: nameSchema('прізвище'),
  email: emailSchema,
  phone: optionalPhoneSchema,
  password: passwordSchema,
  role: z.enum(['GUEST', 'ADMIN', 'HOUSEKEEPER']),
});
type CreateInput = z.input<typeof createSchema>;
type CreateOutput = z.output<typeof createSchema>;

function CreateUserModal({ open, onClose }: { open: boolean; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const form = useForm<CreateInput, unknown, CreateOutput>({
    resolver: zodResolver(createSchema),
    defaultValues: { role: 'HOUSEKEEPER', firstName: '', lastName: '', email: '', phone: '', password: '' },
  });
  const { register, handleSubmit, watch, reset, setError, formState } = form;
  const e = formState.errors;

  const create = useMutation({
    mutationFn: (v: CreateOutput) => adminApi.createUser({ ...v, phone: v.phone || undefined }),
    onSuccess: (u) => {
      toast.success(`Обліковий запис ${u.email} створено`);
      queryClient.invalidateQueries({ queryKey: ['admin-users'] });
      reset();
      onClose();
    },
    onError: (err) => Object.entries(fieldErrors(err)).forEach(([k, m]) => setError(k as keyof CreateInput, { message: m })),
  });
  const resetCreate = create.reset;
  useEffect(() => {
    if (open) resetCreate();
  }, [open, resetCreate]);

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="Новий обліковий запис"
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Скасувати
          </Button>
          <Button icon={<KeyRound size={16} />} loading={create.isPending} onClick={handleSubmit((v) => create.mutate(v))}>
            Створити
          </Button>
        </>
      }
    >
      <form className="stack" onSubmit={handleSubmit((v) => create.mutate(v))} noValidate>
        {create.isError && <ErrorNote>{errorMessage(create.error)}</ErrorNote>}
        <Field label="Роль" error={e.role?.message}>
          {(p) => (
            <select {...p} className="select" {...register('role')}>
              <option value="HOUSEKEEPER">Покоївка</option>
              <option value="ADMIN">Адміністратор</option>
              <option value="GUEST">Гість</option>
            </select>
          )}
        </Field>
        <div className="form-grid">
          <Field label="Ім'я" error={e.firstName?.message}>
            {(p) => <input {...p} className="input" {...register('firstName')} />}
          </Field>
          <Field label="Прізвище" error={e.lastName?.message}>
            {(p) => <input {...p} className="input" {...register('lastName')} />}
          </Field>
        </div>
        <Field label="Електронна пошта (логін)" error={e.email?.message}>
          {(p) => <input {...p} className="input" type="email" {...register('email')} />}
        </Field>
        <Field label="Телефон" error={e.phone?.message}>
          {(p) => <input {...p} className="input" type="tel" {...register('phone')} />}
        </Field>
        <Field label="Тимчасовий пароль" error={e.password?.message} hint="Передайте його працівнику особисто; змінити пароль можна в профілі.">
          {(p) => <input {...p} className="input" type="text" autoComplete="off" {...register('password')} />}
        </Field>
        <PasswordChecklist value={watch('password') ?? ''} />
        <button type="submit" hidden />
      </form>
    </Modal>
  );
}

import { useEffect, useRef, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { ImagePlus, Plus, Star, Trash2 } from 'lucide-react';
import { adminApi, type RoomPayload } from '../../api/endpoints';
import { errorMessage, fieldErrors } from '../../api/client';
import type { Room } from '../../api/types';
import { Badge, Button, ConfirmDialog, EmptyState, ErrorNote, Field, Modal, RoomImage, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';
import { housekeepingLabel, housekeepingTone, money } from '../../lib/format';

/** Керування номерним фондом (UC-07): створення, редагування, фотографії, видалення. */
export function RoomsPage() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const rooms = useQuery({ queryKey: ['admin-rooms'], queryFn: adminApi.rooms });
  const [editing, setEditing] = useState<Room | null>(null);
  const [creating, setCreating] = useState(false);
  const [deleting, setDeleting] = useState<Room | null>(null);

  const remove = useMutation({
    mutationFn: (id: number) => adminApi.deleteRoom(id),
    onSuccess: () => {
      toast.success('Номер видалено або виведено з продажу');
      setDeleting(null);
      queryClient.invalidateQueries({ queryKey: ['admin-rooms'] });
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  return (
    <div className="admin-page">
      <div className="admin-page__head">
        <h1 className="admin-page__title">Номери</h1>
        <Button variant="accent" icon={<Plus size={16} />} onClick={() => setCreating(true)}>
          Додати номер
        </Button>
      </div>
      {rooms.isPending && <Spinner />}
      {rooms.isError && <ErrorNote>{errorMessage(rooms.error)}</ErrorNote>}
      {rooms.data?.length === 0 && (
        <EmptyState title="Номерів ще немає" action={<Button onClick={() => setCreating(true)}>Додати перший номер</Button>} />
      )}
      {rooms.data && rooms.data.length > 0 && (
        <div className="table-wrap">
          <table className="table table--stack">
            <thead>
              <tr>
                <th>Фото</th>
                <th>Номер</th>
                <th>Назва</th>
                <th>Категорія</th>
                <th>Місткість</th>
                <th className="right">Ціна за ніч</th>
                <th>Стан</th>
                <th aria-label="Дії" />
              </tr>
            </thead>
            <tbody>
              {rooms.data.map((r) => (
                <tr key={r.id} className={r.active ? '' : 'is-muted'}>
                  <td data-label="">
                    <div className="table-thumb">
                      <RoomImage src={r.photos[0]?.url} alt="" />
                    </div>
                  </td>
                  <td data-label="Номер">
                    <span className="plate">{r.number}</span>
                  </td>
                  <td data-label="Назва">
                    {r.name}
                    {!r.active && <div><Badge>Не продається</Badge></div>}
                  </td>
                  <td data-label="Категорія">{r.categoryName}</td>
                  <td data-label="Місткість">
                    {r.capacity} гост., {r.beds} сп. м.
                  </td>
                  <td data-label="Ціна за ніч" className="right num">{money(r.pricePerNight)}</td>
                  <td data-label="Стан">
                    <div className="row" style={{ gap: 6 }}>
                      {r.housekeepingStatus && (
                        <Badge tone={housekeepingTone[r.housekeepingStatus]}>{housekeepingLabel[r.housekeepingStatus]}</Badge>
                      )}
                      {r.occupied && <Badge tone="pine">Зайнято</Badge>}
                    </div>
                  </td>
                  <td data-label="" className="right">
                    <div className="row" style={{ justifyContent: 'flex-end', gap: 4 }}>
                      <Button size="sm" variant="ghost" onClick={() => setEditing(r)}>
                        Змінити
                      </Button>
                      <button type="button" className="icon-btn" aria-label={`Видалити номер ${r.number}`} onClick={() => setDeleting(r)}>
                        <Trash2 size={16} />
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <RoomFormModal
        open={creating || editing != null}
        room={editing}
        onClose={() => {
          setCreating(false);
          setEditing(null);
        }}
      />
      <ConfirmDialog
        open={deleting != null}
        title={`Видалити номер ${deleting?.number ?? ''}?`}
        text="Номер з історією бронювань не видаляється, а виводиться з продажу, щоб зберегти звітність. Номер з майбутніми бронюваннями видалити не можна."
        confirmLabel="Видалити"
        danger
        loading={remove.isPending}
        onClose={() => setDeleting(null)}
        onConfirm={() => deleting && remove.mutate(deleting.id)}
      />
    </div>
  );
}

const roomSchema = z.object({
  number: z.string().trim().min(1, 'Вкажіть номер').max(10, 'Не більше 10 символів').regex(/^[\p{L}0-9-]+$/u, 'Лише літери, цифри та дефіс'),
  name: z.string().trim().min(1, 'Вкажіть назву').max(150),
  categoryId: z.coerce.number<string | number>().min(1, 'Оберіть категорію'),
  floor: z.coerce.number<string | number>().int().min(-2).max(200),
  capacity: z.coerce.number<string | number>().int().min(1, 'Від 1 до 20').max(20, 'Від 1 до 20'),
  beds: z.coerce.number<string | number>().int().min(1, 'Від 1 до 20').max(20, 'Від 1 до 20'),
  areaSqm: z.string().trim().refine((v) => v === '' || Number(v) > 0, 'Площа має бути додатною'),
  pricePerNight: z.coerce.number<string | number>({ message: 'Вкажіть ціну' }).min(1, 'Ціна має бути більшою за 0').max(1_000_000),
  description: z.string().max(4000),
  amenities: z.string(),
  active: z.boolean(),
});
type RoomInput = z.input<typeof roomSchema>;
type RoomOutput = z.output<typeof roomSchema>;

function RoomFormModal({ open, room, onClose }: { open: boolean; room: Room | null; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const categories = useQuery({ queryKey: ['admin-categories'], queryFn: adminApi.categories, enabled: open });
  const [current, setCurrent] = useState<Room | null>(room);
  const fileInput = useRef<HTMLInputElement>(null);

  const form = useForm<RoomInput, unknown, RoomOutput>({ resolver: zodResolver(roomSchema) });
  const { register, handleSubmit, reset, setError, formState } = form;

  useEffect(() => {
    if (!open) return;
    setCurrent(room);
    reset({
      number: room?.number ?? '',
      name: room?.name ?? '',
      categoryId: room?.categoryId ?? '',
      floor: room?.floor ?? 1,
      capacity: room?.capacity ?? 2,
      beds: room?.beds ?? 1,
      areaSqm: room?.areaSqm != null ? String(room.areaSqm) : '',
      pricePerNight: room?.pricePerNight ?? '',
      description: room?.description ?? '',
      amenities: room?.amenities.join('\n') ?? '',
      active: room?.active ?? true,
    });
  }, [open, room, reset]);

  const save = useMutation({
    mutationFn: (v: RoomOutput) => {
      const payload: RoomPayload = {
        number: v.number,
        name: v.name,
        categoryId: v.categoryId,
        floor: v.floor,
        capacity: v.capacity,
        beds: v.beds,
        areaSqm: v.areaSqm ? Number(v.areaSqm) : null,
        pricePerNight: v.pricePerNight,
        description: v.description,
        amenities: v.amenities.split('\n').map((s) => s.trim()).filter(Boolean),
        active: v.active,
      };
      return current ? adminApi.updateRoom(current.id, payload) : adminApi.createRoom(payload);
    },
    onSuccess: (saved) => {
      toast.success(current ? 'Номер оновлено' : 'Номер створено. Тепер можна додати фотографії.');
      queryClient.invalidateQueries({ queryKey: ['admin-rooms'] });
      queryClient.invalidateQueries({ queryKey: ['chessboard'] });
      if (current) onClose();
      else setCurrent(saved);
    },
    onError: (err) => Object.entries(fieldErrors(err)).forEach(([k, m]) => setError(k as keyof RoomInput, { message: m })),
  });

  const upload = useMutation({
    mutationFn: (files: File[]) => adminApi.uploadPhotos(current!.id, files),
    onSuccess: (r) => {
      setCurrent(r);
      queryClient.invalidateQueries({ queryKey: ['admin-rooms'] });
      toast.success('Фото завантажено');
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  const photoAction = useMutation({
    mutationFn: ({ id, act }: { id: number; act: 'delete' | 'cover' }) =>
      act === 'delete' ? adminApi.deletePhoto(current!.id, id) : adminApi.coverPhoto(current!.id, id),
    onSuccess: (r) => {
      setCurrent(r);
      queryClient.invalidateQueries({ queryKey: ['admin-rooms'] });
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  const e = formState.errors;
  return (
    <Modal
      open={open}
      onClose={onClose}
      wide
      title={current ? `Номер ${current.number}` : 'Новий номер'}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            {current && !room ? 'Готово' : 'Скасувати'}
          </Button>
          <Button loading={save.isPending} onClick={handleSubmit((v) => save.mutate(v))}>
            {current ? 'Зберегти' : 'Створити номер'}
          </Button>
        </>
      }
    >
      <form className="stack" onSubmit={handleSubmit((v) => save.mutate(v))} noValidate>
        {save.isError && <ErrorNote>{errorMessage(save.error)}</ErrorNote>}
        <div className="form-grid form-grid--3">
          <Field label="Номер кімнати" error={e.number?.message}>
            {(p) => <input {...p} className="input" {...register('number')} />}
          </Field>
          <Field label="Категорія" error={e.categoryId?.message}>
            {(p) => (
              <select {...p} className="select" {...register('categoryId')}>
                <option value="">Оберіть</option>
                {categories.data?.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            )}
          </Field>
          <Field label="Поверх" error={e.floor?.message}>
            {(p) => <input {...p} className="input" type="number" {...register('floor')} />}
          </Field>
          <Field label="Назва" error={e.name?.message} className="span-3">
            {(p) => <input {...p} className="input" {...register('name')} />}
          </Field>
          <Field label="Місткість (гостей)" error={e.capacity?.message}>
            {(p) => <input {...p} className="input" type="number" min={1} max={20} {...register('capacity')} />}
          </Field>
          <Field label="Спальних місць" error={e.beds?.message}>
            {(p) => <input {...p} className="input" type="number" min={1} max={20} {...register('beds')} />}
          </Field>
          <Field label="Площа, м²" error={e.areaSqm?.message}>
            {(p) => <input {...p} className="input" type="number" step="0.1" {...register('areaSqm')} />}
          </Field>
          <Field label="Ціна за ніч, грн" error={e.pricePerNight?.message}>
            {(p) => <input {...p} className="input" type="number" step="0.01" {...register('pricePerNight')} />}
          </Field>
          <Field label="Опис" className="span-3">
            {(p) => <textarea {...p} className="textarea" {...register('description')} />}
          </Field>
          <Field label="Зручності" hint="По одній на рядок" className="span-3">
            {(p) => <textarea {...p} className="textarea" rows={4} {...register('amenities')} />}
          </Field>
        </div>
        <label className="checkbox">
          <input type="checkbox" {...register('active')} />
          <span>Номер доступний для бронювання</span>
        </label>
        <button type="submit" hidden />
      </form>

      {current && (
        <section className="photos">
          <div className="row row--between">
            <h3 className="drawer__title">Фотографії</h3>
            <Button
              variant="secondary"
              size="sm"
              icon={<ImagePlus size={16} />}
              loading={upload.isPending}
              onClick={() => fileInput.current?.click()}
            >
              Завантажити
            </Button>
            <input
              ref={fileInput}
              type="file"
              accept="image/jpeg,image/png,image/webp"
              multiple
              hidden
              onChange={(ev) => {
                const files = Array.from(ev.target.files ?? []);
                if (files.length) upload.mutate(files);
                ev.target.value = '';
              }}
            />
          </div>
          <p className="muted small">JPEG, PNG або WebP до 5 МБ. Перше фото показується в каталозі.</p>
          <div className="photos__grid">
            {current.photos.map((p, i) => (
              <figure key={p.id} className="photos__item">
                <img src={p.url} alt={`Фото ${i + 1}`} />
                <figcaption className="photos__actions">
                  {i === 0 ? (
                    <Badge tone="green">Головне</Badge>
                  ) : (
                    <button type="button" className="icon-btn" aria-label="Зробити головним" onClick={() => photoAction.mutate({ id: p.id, act: 'cover' })}>
                      <Star size={16} />
                    </button>
                  )}
                  <button type="button" className="icon-btn" aria-label="Видалити фото" onClick={() => photoAction.mutate({ id: p.id, act: 'delete' })}>
                    <Trash2 size={16} />
                  </button>
                </figcaption>
              </figure>
            ))}
          </div>
        </section>
      )}
    </Modal>
  );
}

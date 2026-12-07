import { useEffect, useMemo, useRef } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { adminApi } from '../../api/endpoints';
import { errorMessage, fieldErrors } from '../../api/client';
import type { Booking } from '../../api/types';
import { addDaysIso, money, nights, nightsBetween, todayIso } from '../../lib/format';
import { useHotel } from '../../lib/useHotel';
import { emailSchema, nameSchema, phoneSchema } from '../../lib/validation';
import { Button, DefinitionRow, ErrorNote, Field, Modal } from '../ui';
import { useToast } from '../toast';

const schema = z
  .object({
    roomId: z.coerce.number<string | number>().min(1, 'Оберіть номер'),
    checkIn: z.string().min(1, 'Вкажіть дату заїзду'),
    checkOut: z.string().min(1, 'Вкажіть дату виїзду'),
    guests: z.coerce.number<string | number>().min(1, 'Мінімум 1 гість').max(20),
    firstName: nameSchema("ім'я"),
    lastName: nameSchema('прізвище'),
    email: emailSchema,
    phone: phoneSchema,
    notes: z.string().max(1000).optional(),
    confirmed: z.boolean(),
  })
  .refine((v) => v.checkOut > v.checkIn, { path: ['checkOut'], message: 'Виїзд має бути пізніше за заїзд' });

type FormInput = z.input<typeof schema>;
type FormOutput = z.output<typeof schema>;

interface Props {
  open: boolean;
  onClose: () => void;
  /** Бронювання для редагування; без нього — створення нового. */
  booking?: Booking;
  preset?: { roomId: number; checkIn: string; checkOut: string };
  onSaved?: (booking: Booking) => void;
}

/**
 * Створення та редагування бронювання адміністратором (UC-06): вибір номера і дат,
 * дані гостя з валідацією полів, попередній розрахунок вартості.
 */
export function BookingFormModal({ open, onClose, booking, preset, onSaved }: Props) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const { data: hotel } = useHotel();
  const rooms = useQuery({ queryKey: ['admin-rooms'], queryFn: adminApi.rooms, enabled: open });
  const editing = Boolean(booking);
  const inHouse = booking?.status === 'CHECKED_IN';

  const defaults = useMemo<FormInput>(
    () => ({
      roomId: booking?.roomId ?? preset?.roomId ?? '',
      checkIn: booking?.checkIn ?? preset?.checkIn ?? todayIso(),
      checkOut: booking?.checkOut ?? preset?.checkOut ?? addDaysIso(todayIso(), 1),
      guests: booking?.guestsCount ?? 1,
      firstName: booking?.guestFirstName ?? '',
      lastName: booking?.guestLastName ?? '',
      email: booking?.guestEmail ?? '',
      phone: booking?.guestPhone ?? '',
      notes: booking?.notes ?? '',
      confirmed: true,
    }),
    [booking, preset],
  );

  const form = useForm<FormInput, unknown, FormOutput>({ resolver: zodResolver(schema), defaultValues: defaults, mode: 'onTouched' });
  const { register, handleSubmit, watch, reset, setError, formState, getValues, setValue } = form;

  // номер, обраний на «Шахматці», підставляється ще до завантаження списку номерів, тож <select>
  // не має відповідного варіанта й показує «Оберіть номер»; коли список прийшов — повторно задаємо значення
  useEffect(() => {
    if (rooms.data) setValue('roomId', getValues('roomId'));
  }, [rooms.data, getValues, setValue]);

  const roomId = Number(watch('roomId'));
  const checkIn = watch('checkIn');
  const checkOut = watch('checkOut');
  const guests = Number(watch('guests')) || 1;
  const room = rooms.data?.find((r) => r.id === roomId);
  const n = checkIn && checkOut && checkOut > checkIn ? nightsBetween(checkIn, checkOut) : 0;
  const price = booking && booking.roomId === roomId ? booking.pricePerNight : room?.pricePerNight ?? 0;
  const tax = (hotel?.touristTaxPerGuestNight ?? 0) * guests * n;

  const save = useMutation({
    mutationFn: (v: FormOutput) => {
      const guest = { firstName: v.firstName, lastName: v.lastName, email: v.email, phone: v.phone };
      const base = { roomId: v.roomId, checkIn: v.checkIn, checkOut: v.checkOut, guests: v.guests, guest, notes: v.notes || undefined };
      return booking ? adminApi.updateBooking(booking.id, base) : adminApi.createBooking({ ...base, confirmed: v.confirmed });
    },
    onSuccess: (saved) => {
      toast.success(editing ? 'Зміни збережено' : `Бронювання ${saved.code} створено`);
      queryClient.invalidateQueries({ queryKey: ['chessboard'] });
      queryClient.invalidateQueries({ queryKey: ['admin-bookings'] });
      queryClient.invalidateQueries({ queryKey: ['admin-booking'] });
      queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      onSaved?.(saved);
      onClose();
    },
    onError: (err) => {
      Object.entries(fieldErrors(err)).forEach(([k, m]) => {
        const key = k.startsWith('guest.') ? k.slice(6) : k;
        setError(key as keyof FormInput, { message: m });
      });
    },
  });

  // форму заповнюємо лише в момент відкриття: фонове оновлення бронювання не стирає введене,
  // а помилка попередньої спроби не показується при повторному відкритті
  const wasOpen = useRef(false);
  const resetSave = save.reset;
  useEffect(() => {
    if (open && !wasOpen.current) {
      reset(defaults);
      resetSave();
    }
    wasOpen.current = open;
  }, [open, defaults, reset, resetSave]);

  const e = formState.errors;
  return (
    <Modal
      open={open}
      onClose={onClose}
      wide
      title={editing ? `Редагування бронювання ${booking!.code}` : 'Нове бронювання'}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Скасувати
          </Button>
          <Button loading={save.isPending} onClick={handleSubmit((v) => save.mutate(v))}>
            {editing ? 'Зберегти зміни' : 'Створити бронювання'}
          </Button>
        </>
      }
    >
      <form className="stack" onSubmit={handleSubmit((v) => save.mutate(v))} noValidate>
        {save.isError && <ErrorNote>{errorMessage(save.error)}</ErrorNote>}
        <fieldset className="form-section">
          <legend>Проживання</legend>
          <div className="form-grid">
            <Field
              label="Номер"
              error={e.roomId?.message}
              className="span-2"
              hint={inHouse ? 'Гість проживає: можна змінити лише дату виїзду та кількість гостей' : undefined}
            >
              {(p) =>
                inHouse ? (
                  <>
                    <input type="hidden" {...register('roomId')} />
                    <input {...p} className="input" readOnly value={`${booking!.roomNumber} — ${booking!.roomName}`} />
                  </>
                ) : (
                  <select {...p} className="select" {...register('roomId')}>
                    <option value="">Оберіть номер</option>
                    {rooms.data
                      ?.filter((r) => r.active || r.id === booking?.roomId)
                      .map((r) => (
                        <option key={r.id} value={r.id}>
                          {r.number} — {r.name} (до {r.capacity} гост., {money(r.pricePerNight)})
                        </option>
                      ))}
                  </select>
                )
              }
            </Field>
            <Field label="Заїзд" error={e.checkIn?.message}>
              {(p) => <input {...p} className="input" type="date" readOnly={inHouse} {...register('checkIn')} />}
            </Field>
            <Field label="Виїзд" error={e.checkOut?.message}>
              {(p) => <input {...p} className="input" type="date" {...register('checkOut')} />}
            </Field>
            <Field label="Кількість гостей" error={e.guests?.message}>
              {(p) => <input {...p} className="input" type="number" min={1} max={room?.capacity ?? 20} {...register('guests')} />}
            </Field>
          </div>
        </fieldset>
        <fieldset className="form-section">
          <legend>Гість</legend>
          <div className="form-grid">
            <Field label="Ім'я" error={e.firstName?.message}>
              {(p) => <input {...p} className="input" {...register('firstName')} />}
            </Field>
            <Field label="Прізвище" error={e.lastName?.message}>
              {(p) => <input {...p} className="input" {...register('lastName')} />}
            </Field>
            <Field label="Електронна пошта" error={e.email?.message}>
              {(p) => <input {...p} className="input" type="email" {...register('email')} />}
            </Field>
            <Field label="Телефон" error={e.phone?.message}>
              {(p) => <input {...p} className="input" type="tel" placeholder="+380…" {...register('phone')} />}
            </Field>
            <Field label="Примітки" className="span-2">
              {(p) => <textarea {...p} className="textarea" {...register('notes')} />}
            </Field>
          </div>
        </fieldset>
        {!editing && (
          <label className="checkbox">
            <input type="checkbox" {...register('confirmed')} />
            <span>Одразу підтвердити (гарантоване бронювання з оплатою на рецепції)</span>
          </label>
        )}
        {n > 0 && price > 0 && (
          <dl className="def-list estimate">
            <DefinitionRow label={`${money(price)} × ${nights(n)}`}>{money(price * n)}</DefinitionRow>
            <DefinitionRow label="Туристичний збір">{money(tax)}</DefinitionRow>
            <DefinitionRow label="Разом (попередньо)" strong>
              {money(price * n + tax)}
            </DefinitionRow>
          </dl>
        )}
        <button type="submit" hidden />
      </form>
    </Modal>
  );
}

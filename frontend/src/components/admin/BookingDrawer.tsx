import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { BedDouble, CalendarCheck2, DoorOpen, LogIn, LogOut, Pencil, Undo2, Wallet, XCircle } from 'lucide-react';
import { adminApi, type StatusAction } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { Booking, PaymentMethod } from '../../api/types';
import {
  bookingStatusLabel,
  bookingStatusTone,
  dateTime,
  guestsLabel,
  longDate,
  methodInline,
  money,
  nights,
  paymentStatusLabel,
  paymentStatusTone,
  todayIso,
  txStatusLabel,
} from '../../lib/format';
import { BookingSummary } from '../BookingSummary';
import { Badge, Button, ConfirmDialog, DefinitionRow, ErrorNote, Field, InfoNote, Modal, Spinner } from '../ui';
import { useToast } from '../toast';
import { BookingFormModal } from './BookingFormModal';

/**
 * Картка бронювання для адміністратора: деталі, підтвердження, поселення / виселення (UC-08),
 * прийом оплати на рецепції, повернення коштів, редагування та детальна історія подій.
 */
export function BookingDrawer({ bookingId, onClose }: { bookingId: number | null; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [editOpen, setEditOpen] = useState(false);
  const [cancelOpen, setCancelOpen] = useState(false);
  const [cancelReason, setCancelReason] = useState('');
  const [panel, setPanel] = useState<'none' | 'payment' | 'refund'>('none');
  const [shownId, setShownId] = useState(bookingId);

  // Картка лишається змонтованою між бронюваннями: скидаємо введене для попереднього
  if (bookingId !== shownId) {
    setShownId(bookingId);
    setEditOpen(false);
    setCancelOpen(false);
    setCancelReason('');
    setPanel('none');
  }

  const details = useQuery({
    queryKey: ['admin-booking', bookingId],
    queryFn: () => adminApi.booking(bookingId!),
    enabled: bookingId != null,
  });

  const refreshAll = () => {
    queryClient.invalidateQueries({ queryKey: ['admin-booking', bookingId] });
    queryClient.invalidateQueries({ queryKey: ['chessboard'] });
    queryClient.invalidateQueries({ queryKey: ['admin-bookings'] });
    queryClient.invalidateQueries({ queryKey: ['dashboard'] });
    queryClient.invalidateQueries({ queryKey: ['finance'] });
  };

  const action = useMutation({
    mutationFn: ({ act, reason }: { act: StatusAction; reason?: string }) => adminApi.bookingAction(bookingId!, act, reason),
    onSuccess: (_, { act }) => {
      const messages: Record<StatusAction, string> = {
        CONFIRM: 'Бронювання підтверджено',
        CHECK_IN: 'Гостя заселено',
        CHECK_OUT: 'Гостя виселено, номер передано на прибирання',
        CANCEL: 'Бронювання скасовано',
      };
      toast.success(messages[act]);
      setCancelOpen(false);
      setCancelReason('');
      refreshAll();
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  const b = details.data?.booking;
  const today = todayIso();

  return (
    <Modal open={bookingId != null} onClose={onClose} side title={b ? `Бронювання ${b.code}` : 'Бронювання'}>
      {details.isPending && <Spinner />}
      {details.isError && <ErrorNote>{errorMessage(details.error)}</ErrorNote>}
      {b && details.data && (
        <div className="drawer">
          <div className="row">
            <Badge tone={bookingStatusTone[b.status]}>{bookingStatusLabel[b.status]}</Badge>
            <Badge tone={paymentStatusTone[b.paymentStatus]}>{paymentStatusLabel[b.paymentStatus]}</Badge>
            {b.source === 'ONLINE' ? <Badge>Онлайн</Badge> : <Badge>Рецепція</Badge>}
            {b.refundRequested && <Badge tone="berry">Очікує повернення</Badge>}
          </div>

          <section className="drawer__section">
            <p className="drawer__guest">
              {b.guestFirstName} {b.guestLastName}
            </p>
            <p className="muted">
              <a href={`mailto:${b.guestEmail}`}>{b.guestEmail}</a>
              {b.guestPhone && (
                <>
                  , <a href={`tel:${b.guestPhone}`}>{b.guestPhone}</a>
                </>
              )}
            </p>
            <dl className="def-list">
              <DefinitionRow label="Номер">
                <span className="row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                  <BedDouble size={15} aria-hidden /> {b.roomNumber}, {b.roomName}
                </span>
              </DefinitionRow>
              <DefinitionRow label="Заїзд">{longDate(b.checkIn)}</DefinitionRow>
              <DefinitionRow label="Виїзд">{longDate(b.checkOut)}</DefinitionRow>
              <DefinitionRow label="Тривалість">
                {nights(b.nights)}, {guestsLabel(b.guestsCount)}
              </DefinitionRow>
              {b.checkedInAt && <DefinitionRow label="Фактичний заїзд">{dateTime(b.checkedInAt)}</DefinitionRow>}
              {b.checkedOutAt && <DefinitionRow label="Фактичний виїзд">{dateTime(b.checkedOutAt)}</DefinitionRow>}
              {b.notes && <DefinitionRow label="Примітки">{b.notes}</DefinitionRow>}
              {b.cancellationReason && <DefinitionRow label="Причина скасування">{b.cancellationReason}</DefinitionRow>}
            </dl>
          </section>

          <section className="drawer__section">
            <h3 className="drawer__title">Розрахунок</h3>
            <BookingSummary booking={b} />
          </section>

          <div className="drawer__actions">
            {b.status === 'PENDING' && (
              <Button icon={<CalendarCheck2 size={16} />} loading={action.isPending} onClick={() => action.mutate({ act: 'CONFIRM' })}>
                Підтвердити
              </Button>
            )}
            {(b.status === 'PENDING' || b.status === 'CONFIRMED') && (
              <Button
                icon={<LogIn size={16} />}
                loading={action.isPending}
                disabled={b.balanceDue > 0 || b.checkIn > today}
                title={b.balanceDue > 0 ? 'Спершу прийміть повну оплату' : b.checkIn > today ? 'Заїзд ще не настав' : undefined}
                onClick={() => action.mutate({ act: 'CHECK_IN' })}
              >
                Заселити
              </Button>
            )}
            {b.status === 'CHECKED_IN' && (
              <Button
                icon={<LogOut size={16} />}
                loading={action.isPending}
                disabled={b.balanceDue > 0}
                title={b.balanceDue > 0 ? 'Є неоплачений борг' : undefined}
                onClick={() => action.mutate({ act: 'CHECK_OUT' })}
              >
                Виселити
              </Button>
            )}
            {b.balanceDue > 0 && ['PENDING', 'CONFIRMED', 'CHECKED_IN'].includes(b.status) && (
              <Button variant="secondary" icon={<Wallet size={16} />} onClick={() => setPanel(panel === 'payment' ? 'none' : 'payment')}>
                Прийняти оплату
              </Button>
            )}
            {(b.refundable > 0 || (b.netPaid > 0 && (b.status === 'CANCELLED' || b.status === 'CHECKED_OUT'))) && (
              <Button variant="secondary" icon={<Undo2 size={16} />} onClick={() => setPanel(panel === 'refund' ? 'none' : 'refund')}>
                Повернути кошти
              </Button>
            )}
            {['PENDING', 'CONFIRMED', 'CHECKED_IN'].includes(b.status) && (
              <Button variant="ghost" icon={<Pencil size={16} />} onClick={() => setEditOpen(true)}>
                Редагувати
              </Button>
            )}
            {(b.status === 'PENDING' || b.status === 'CONFIRMED') && (
              <Button variant="danger" icon={<XCircle size={16} />} onClick={() => setCancelOpen(true)}>
                Скасувати
              </Button>
            )}
          </div>
          {b.balanceDue > 0 && (b.status === 'CONFIRMED' || b.status === 'PENDING') && b.checkIn <= today && (
            <InfoNote tone="warning">Заселення стане доступним після повної оплати ({money(b.balanceDue)}).</InfoNote>
          )}

          {panel === 'payment' && <PaymentForm booking={b} onDone={() => { setPanel('none'); refreshAll(); }} />}
          {panel === 'refund' && <RefundForm booking={b} onDone={() => { setPanel('none'); refreshAll(); }} />}
          {b.refundRequested && panel !== 'refund' && <DismissRefund booking={b} onDone={refreshAll} />}

          {details.data.payments.length > 0 && (
            <section className="drawer__section">
              <h3 className="drawer__title">Транзакції</h3>
              <ul className="tx-list">
                {details.data.payments.map((p) => (
                  <li key={p.id} className="tx-list__item">
                    <div>
                      <p>
                        {p.type === 'REFUND' ? 'Повернення' : 'Оплата'}, {methodInline[p.method]}
                        {p.cardLast4 && ` •••• ${p.cardLast4}`}
                      </p>
                      <p className="muted small">
                        {dateTime(p.createdAt)}, {txStatusLabel[p.status].toLowerCase()}
                        {p.failureReason && ` — ${p.failureReason}`}
                      </p>
                    </div>
                    <span className={`num ${p.type === 'REFUND' ? 'text-berry' : ''}`}>
                      {p.type === 'REFUND' ? '−' : '+'}
                      {money(p.amount)}
                    </span>
                  </li>
                ))}
              </ul>
            </section>
          )}

          <section className="drawer__section">
            <h3 className="drawer__title">Історія</h3>
            <ol className="timeline">
              {details.data.events.map((e, i) => (
                <li key={i} className="timeline__item">
                  <p>{e.message}</p>
                  <p className="muted small">
                    {dateTime(e.createdAt)}, {e.actorName ?? 'Система'}
                  </p>
                </li>
              ))}
            </ol>
          </section>
        </div>
      )}

      {b && (
        <BookingFormModal open={editOpen} onClose={() => setEditOpen(false)} booking={b} onSaved={refreshAll} />
      )}
      <ConfirmDialog
        open={cancelOpen}
        title="Скасувати бронювання?"
        text={
          b && b.netPaid > 0
            ? `Гість сплатив ${money(b.netPaid)}. Після скасування бронювання з'явиться в списку запитів на повернення коштів.`
            : 'Дати стануть доступними для інших бронювань.'
        }
        confirmLabel="Скасувати бронювання"
        cancelLabel="Залишити"
        danger
        loading={action.isPending}
        onClose={() => {
          setCancelOpen(false);
          setCancelReason('');
        }}
        onConfirm={() => action.mutate({ act: 'CANCEL', reason: cancelReason.trim() || undefined })}
      >
        <Field label="Причина">
          {(p) => <input {...p} className="input" maxLength={500} value={cancelReason} onChange={(e) => setCancelReason(e.target.value)} />}
        </Field>
      </ConfirmDialog>
    </Modal>
  );
}

function PaymentForm({ booking, onDone }: { booking: Booking; onDone: () => void }) {
  const toast = useToast();
  const [amount, setAmount] = useState(String(booking.balanceDue));
  const [method, setMethod] = useState<PaymentMethod>('CASH');
  const pay = useMutation({
    mutationFn: () => adminApi.recordPayment(booking.id, Number(amount), method),
    onSuccess: () => {
      toast.success('Оплату зафіксовано');
      onDone();
    },
  });
  const invalid = !(Number(amount) > 0 && Number(amount) <= booking.balanceDue);
  return (
    <section className="drawer__form">
      <h3 className="drawer__title">Оплата на рецепції</h3>
      {pay.isError && <ErrorNote>{errorMessage(pay.error)}</ErrorNote>}
      <div className="form-grid">
        <Field label="Сума, грн" error={amount && invalid ? `Від 0,01 до ${money(booking.balanceDue)}` : undefined}>
          {(p) => <input {...p} className="input" type="number" step="0.01" min="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} />}
        </Field>
        <Field label="Спосіб">
          {(p) => (
            <select {...p} className="select" value={method} onChange={(e) => setMethod(e.target.value as PaymentMethod)}>
              <option value="CASH">Готівка</option>
              <option value="CARD_TERMINAL">Картка (POS-термінал)</option>
            </select>
          )}
        </Field>
      </div>
      <Button icon={<DoorOpen size={16} />} loading={pay.isPending} disabled={invalid} onClick={() => pay.mutate()}>
        Зафіксувати оплату
      </Button>
    </section>
  );
}

function RefundForm({ booking, onDone }: { booking: Booking; onDone: () => void }) {
  const toast = useToast();
  const max = booking.status === 'CANCELLED' || booking.status === 'CHECKED_OUT' ? booking.netPaid : booking.refundable;
  const [amount, setAmount] = useState(String(booking.refundRequested ? booking.suggestedRefund : max));
  const [method, setMethod] = useState<'ORIGINAL' | 'CASH'>('ORIGINAL');
  const [reason, setReason] = useState('');
  const refund = useMutation({
    mutationFn: () => adminApi.refund(booking.id, Number(amount), method, reason.trim() || undefined),
    onSuccess: (b) => {
      if (b.refundedAmount > booking.refundedAmount) {
        toast.success('Повернення виконано');
      } else {
        toast.error('Платіжна система відхилила повернення. Деталі — в транзакціях.');
      }
      onDone();
    },
  });
  const invalid = !(Number(amount) > 0 && Number(amount) <= max);
  return (
    <section className="drawer__form">
      <h3 className="drawer__title">Повернення коштів</h3>
      {booking.refundRequested && (
        <InfoNote>
          За умовами скасування рекомендовано повернути {money(booking.suggestedRefund)} з {money(booking.netPaid)}.
        </InfoNote>
      )}
      {refund.isError && <ErrorNote>{errorMessage(refund.error)}</ErrorNote>}
      <div className="form-grid">
        <Field label="Сума, грн" error={amount && invalid ? `Від 0,01 до ${money(max)}` : undefined}>
          {(p) => <input {...p} className="input" type="number" step="0.01" min="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} />}
        </Field>
        <Field label="Спосіб">
          {(p) => (
            <select {...p} className="select" value={method} onChange={(e) => setMethod(e.target.value as 'ORIGINAL' | 'CASH')}>
              <option value="ORIGINAL">На картку оплати</option>
              <option value="CASH">Готівкою</option>
            </select>
          )}
        </Field>
        <Field label="Коментар" className="span-2">
          {(p) => <input {...p} className="input" value={reason} onChange={(e) => setReason(e.target.value)} />}
        </Field>
      </div>
      <Button variant="danger" icon={<Undo2 size={16} />} loading={refund.isPending} disabled={invalid} onClick={() => refund.mutate()}>
        Повернути {Number(amount) > 0 ? money(Number(amount)) : ''}
      </Button>
    </section>
  );
}

function DismissRefund({ booking, onDone }: { booking: Booking; onDone: () => void }) {
  const toast = useToast();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState('За умовами тарифу');
  const dismiss = useMutation({
    mutationFn: () => adminApi.dismissRefund(booking.id, reason.trim() || undefined),
    onSuccess: () => {
      toast.success('Запит на повернення закрито');
      setOpen(false);
      onDone();
    },
    onError: (err) => toast.error(errorMessage(err)),
  });
  return (
    <>
      <InfoNote tone="warning">
        Гість скасував оплачене бронювання. Поверніть кошти або{' '}
        <button type="button" className="link-btn" onClick={() => setOpen(true)}>
          закрийте запит без повернення
        </button>
        .
      </InfoNote>
      <ConfirmDialog
        open={open}
        title="Закрити запит без повернення?"
        text={`Гість сплатив ${money(booking.netPaid)}. Кошти не буде повернено, запит зникне зі списку повернень.`}
        confirmLabel="Закрити без повернення"
        cancelLabel="Назад"
        danger
        loading={dismiss.isPending}
        onClose={() => setOpen(false)}
        onConfirm={() => dismiss.mutate()}
      >
        <Field label="Причина">
          {(p) => <input {...p} className="input" maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />}
        </Field>
      </ConfirmDialog>
    </>
  );
}

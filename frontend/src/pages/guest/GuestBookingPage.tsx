import { useEffect, useRef, useState } from 'react';
import { Link, useParams } from 'react-router';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, CreditCard } from 'lucide-react';
import { bookingApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import { BookingSummary } from '../../components/BookingSummary';
import { Badge, Button, ConfirmDialog, DefinitionRow, ErrorNote, Field, InfoNote, RoomImage, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';
import {
  bookingStatusLabel,
  bookingStatusTone,
  dateTime,
  days,
  guestsLabel,
  longDate,
  methodLabel,
  money,
  nights,
  paymentStatusLabel,
  paymentStatusTone,
  txStatusLabel,
} from '../../lib/format';
import { useHotel } from '../../lib/useHotel';

/** Деталі бронювання гостя: онлайн-оплата (UC-04) та скасування (FR-08). */
export function GuestBookingPage() {
  const { id } = useParams();
  const bookingId = Number(id);
  const { data: hotel } = useHotel();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [cancelOpen, setCancelOpen] = useState(false);
  const [reason, setReason] = useState('');

  const details = useQuery({ queryKey: ['my-booking', bookingId], queryFn: () => bookingApi.get(bookingId) });

  const pay = useMutation({
    mutationFn: () => bookingApi.pay(bookingId),
    // переадресація на захищену сторінку платіжного шлюзу
    onSuccess: (res) => window.location.assign(res.redirectUrl),
    onError: (err) => toast.error(errorMessage(err)),
  });

  const cancel = useMutation({
    mutationFn: () => bookingApi.cancel(bookingId, reason.trim() || undefined),
    onSuccess: () => {
      setCancelOpen(false);
      toast.success('Бронювання скасовано');
      queryClient.invalidateQueries({ queryKey: ['my-booking', bookingId] });
      queryClient.invalidateQueries({ queryKey: ['my-bookings'] });
      queryClient.invalidateQueries({ queryKey: ['room-busy'] });
      queryClient.invalidateQueries({ queryKey: ['search'] });
    },
  });
  const [holdExpired, setHoldExpired] = useState(false);

  if (details.isPending) return <div className="container page"><Spinner /></div>;
  if (details.isError) {
    return (
      <div className="container page">
        <ErrorNote>{errorMessage(details.error)}</ErrorNote>
      </div>
    );
  }
  const { booking: b, payments } = details.data;
  const paid = b.netPaid > 0;

  return (
    <div className="container page">
      <Link to="/account/bookings" className="back-link">
        <ArrowLeft size={16} aria-hidden /> Мої бронювання
      </Link>
      <div className="booking-head">
        <div>
          <p className="muted">Бронювання</p>
          <h1 className="booking-head__code">{b.code}</h1>
        </div>
        <div className="row">
          <Badge tone={bookingStatusTone[b.status]}>{bookingStatusLabel[b.status]}</Badge>
          {b.status !== 'CANCELLED' && <Badge tone={paymentStatusTone[b.paymentStatus]}>{paymentStatusLabel[b.paymentStatus]}</Badge>}
        </div>
      </div>

      <div className="checkout">
        <div className="stack">
          <section className="panel checkout__room">
            <div className="checkout__thumb">
              <RoomImage src={b.roomPhotoUrl} alt="" />
            </div>
            <div>
              <span className="plate">№ {b.roomNumber}</span>
              <h2 className="checkout__room-name">{b.roomName}</h2>
              <p className="muted">{b.categoryName}</p>
            </div>
          </section>
          <section className="panel">
            <h2 className="panel__title">Проживання</h2>
            <dl className="def-list">
              <DefinitionRow label="Заїзд">
                {longDate(b.checkIn)}, з {hotel?.checkInTime}
              </DefinitionRow>
              <DefinitionRow label="Виїзд">
                {longDate(b.checkOut)}, до {hotel?.checkOutTime}
              </DefinitionRow>
              <DefinitionRow label="Тривалість">{nights(b.nights)}</DefinitionRow>
              <DefinitionRow label="Гості">{guestsLabel(b.guestsCount)}</DefinitionRow>
              <DefinitionRow label="Гість">
                {b.guestFirstName} {b.guestLastName}
              </DefinitionRow>
              {b.notes && <DefinitionRow label="Побажання">{b.notes}</DefinitionRow>}
            </dl>
            {b.status === 'CANCELLED' && (
              <InfoNote tone="warning">
                Скасовано {dateTime(b.cancelledAt)}. {b.cancellationReason}
                {b.refundRequested && ' Повернення коштів опрацьовує адміністратор.'}
              </InfoNote>
            )}
          </section>
          {payments.length > 0 && (
            <section className="panel">
              <h2 className="panel__title">Платежі</h2>
              <div className="table-wrap">
                <table className="table table--stack">
                  <thead>
                    <tr>
                      <th>Дата</th>
                      <th>Операція</th>
                      <th>Статус</th>
                      <th className="right">Сума</th>
                    </tr>
                  </thead>
                  <tbody>
                    {payments.map((p) => (
                      <tr key={p.id}>
                        <td data-label="Дата">{dateTime(p.createdAt)}</td>
                        <td data-label="Операція">
                          {p.type === 'REFUND' ? 'Повернення' : 'Оплата'} ({methodLabel[p.method]}
                          {p.cardLast4 ? `, •••• ${p.cardLast4}` : ''})
                        </td>
                        <td data-label="Статус">
                          {txStatusLabel[p.status]}
                          {p.failureReason && p.status === 'FAILED' && <span className="muted"> — {p.failureReason}</span>}
                        </td>
                        <td data-label="Сума" className="right num">
                          {p.type === 'REFUND' ? '−' : ''}
                          {money(p.amount)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          )}
        </div>

        <aside className="panel checkout__total">
          <h2 className="panel__title">Вартість</h2>
          <BookingSummary booking={b} />
          {b.canPay && !holdExpired && (
            <>
              {b.status === 'PENDING' && b.holdExpiresAt && (
                <HoldTimer
                  until={b.holdExpiresAt}
                  onExpire={() => {
                    setHoldExpired(true);
                    // сервер скасовує прострочене бронювання планувальником — підтягуємо новий стан
                    window.setTimeout(() => queryClient.invalidateQueries({ queryKey: ['my-booking', bookingId] }), 2000);
                  }}
                />
              )}
              <Button
                variant="accent"
                size="lg"
                block
                icon={<CreditCard size={18} />}
                loading={pay.isPending}
                onClick={() => pay.mutate()}
              >
                Оплатити {money(b.balanceDue)}
              </Button>
              <p className="field__hint">Вас буде перенаправлено на захищену сторінку платіжної системи.</p>
            </>
          )}
          {b.canPay && holdExpired && b.status === 'PENDING' && (
            <InfoNote tone="warning">Час на оплату вичерпано. Бронювання буде скасовано автоматично.</InfoNote>
          )}
          {b.paymentStatus === 'PAID' && b.status === 'CONFIRMED' && (
            <InfoNote tone="success">Бронювання оплачено. Ваучер надіслано на {b.guestEmail}.</InfoNote>
          )}
          {b.canCancel && (
            <Button variant="danger" block onClick={() => setCancelOpen(true)}>
              Скасувати бронювання
            </Button>
          )}
        </aside>
      </div>

      <ConfirmDialog
        open={cancelOpen}
        title="Скасувати бронювання?"
        text={
          paid
            ? `Сплачені кошти буде повернено згідно з умовами: повністю — при скасуванні не пізніше ніж за ${days(hotel?.freeCancellationDays ?? 0)} до заїзду, інакше ${hotel?.lateCancellationRefundPercent}%.`
            : 'Номер стане доступним для інших гостей.'
        }
        confirmLabel="Скасувати бронювання"
        cancelLabel="Залишити бронювання"
        danger
        loading={cancel.isPending}
        onConfirm={() => cancel.mutate()}
        onClose={() => setCancelOpen(false)}
      >
        <Field label="Причина (необов'язково)">
          {(p) => <input {...p} className="input" maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />}
        </Field>
        {cancel.isError && <ErrorNote>{errorMessage(cancel.error)}</ErrorNote>}
      </ConfirmDialog>
    </div>
  );
}

/** Зворотний відлік часу утримання номера до оплати. */
function HoldTimer({ until, onExpire }: { until: string; onExpire: () => void }) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const t = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(t);
  }, []);
  const left = Math.max(0, new Date(until).getTime() - now);
  const expired = left === 0;
  // актуальний обробник без перезапуску ефекту: onExpire викликається один раз, коли час вичерпано
  const onExpireRef = useRef(onExpire);
  useEffect(() => {
    onExpireRef.current = onExpire;
  });
  useEffect(() => {
    if (expired) onExpireRef.current();
  }, [expired]);
  const minutes = Math.floor(left / 60000);
  const seconds = Math.floor((left % 60000) / 1000);
  return (
    <InfoNote tone={left < 5 * 60000 ? 'warning' : 'info'}>
      Номер утримується ще{' '}
      <strong className="num">
        {minutes}:{String(seconds).padStart(2, '0')}
      </strong>
      . Неоплачене бронювання буде скасовано автоматично.
    </InfoNote>
  );
}

import { Link } from 'react-router';
import { useQuery } from '@tanstack/react-query';
import { bookingApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { Booking } from '../../api/types';
import { Badge, EmptyState, ErrorNote, RoomImage, Spinner } from '../../components/ui';
import {
  bookingStatusLabel,
  bookingStatusTone,
  guestsLabel,
  money,
  nights,
  paymentStatusLabel,
  paymentStatusTone,
  stayRange,
  todayIso,
} from '../../lib/format';

/** «Мої бронювання» — список бронювань гостя. */
export function MyBookingsPage() {
  const { data, isPending, isError, error } = useQuery({ queryKey: ['my-bookings'], queryFn: bookingApi.list });
  const today = todayIso();

  if (isPending) return <div className="container page"><Spinner /></div>;
  if (isError) return <div className="container page"><ErrorNote>{errorMessage(error)}</ErrorNote></div>;

  const upcoming = data.filter((b) => ['PENDING', 'CONFIRMED', 'CHECKED_IN'].includes(b.status) && b.checkOut >= today);
  const past = data.filter((b) => !upcoming.includes(b));

  return (
    <div className="container page">
      <h1 className="page-title">Мої бронювання</h1>
      {data.length === 0 ? (
        <EmptyState
          title="У вас ще немає бронювань"
          action={
            <Link to="/" className="btn btn--accent btn--md">
              Знайти номер
            </Link>
          }
        >
          Оберіть дати та номер — бронювання з'явиться тут.
        </EmptyState>
      ) : (
        <div className="stack">
          {upcoming.length > 0 && (
            <section aria-labelledby="upcoming">
              <h2 id="upcoming" className="section-title">
                Майбутні та поточні
              </h2>
              <div className="booking-list">
                {upcoming.map((b) => (
                  <BookingItem key={b.id} booking={b} />
                ))}
              </div>
            </section>
          )}
          {past.length > 0 && (
            <section aria-labelledby="past">
              <h2 id="past" className="section-title">
                Минулі та скасовані
              </h2>
              <div className="booking-list">
                {past.map((b) => (
                  <BookingItem key={b.id} booking={b} />
                ))}
              </div>
            </section>
          )}
        </div>
      )}
    </div>
  );
}

function BookingItem({ booking: b }: { booking: Booking }) {
  return (
    <Link to={`/account/bookings/${b.id}`} className="booking-item">
      <div className="booking-item__img">
        <RoomImage src={b.roomPhotoUrl} alt="" />
      </div>
      <div className="booking-item__body">
        <div className="row">
          <Badge tone={bookingStatusTone[b.status]}>{bookingStatusLabel[b.status]}</Badge>
          {b.status !== 'CANCELLED' && <Badge tone={paymentStatusTone[b.paymentStatus]}>{paymentStatusLabel[b.paymentStatus]}</Badge>}
        </div>
        <p className="booking-item__title">{b.roomName}</p>
        <p className="muted">
          {stayRange(b.checkIn, b.checkOut)}, {nights(b.nights)}, {guestsLabel(b.guestsCount)}
        </p>
      </div>
      <div className="booking-item__side">
        <span className="booking-item__code">{b.code}</span>
        <span className="num">{money(b.totalAmount)}</span>
        {b.canPay && <span className="text-berry">Очікує оплати</span>}
      </div>
    </Link>
  );
}

import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ChevronLeft, ChevronRight, Plus } from 'lucide-react';
import { adminApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { Booking } from '../../api/types';
import { BookingDrawer } from '../../components/admin/BookingDrawer';
import { BookingFormModal } from '../../components/admin/BookingFormModal';
import { Chessboard, ChessLegend } from '../../components/admin/Chessboard';
import { Badge, Button, ErrorNote, Spinner } from '../../components/ui';
import { addDaysIso, longDate, money, paymentStatusLabel, paymentStatusTone, todayIso } from '../../lib/format';

/** Панель управління адміністратора: показники дня та «Шахматка» (рис. 4.5 ТЗ). */
export function DashboardPage() {
  const [from, setFrom] = useState(() => addDaysIso(todayIso(), -2));
  const [days, setDays] = useState(21);
  const [openId, setOpenId] = useState<number | null>(null);
  const [create, setCreate] = useState<{ roomId: number; checkIn: string; checkOut: string } | null>(null);
  const [newOpen, setNewOpen] = useState(false);

  const dashboard = useQuery({ queryKey: ['dashboard'], queryFn: adminApi.dashboard, refetchInterval: 60_000 });
  const chess = useQuery({
    queryKey: ['chessboard', from, days],
    queryFn: () => adminApi.chessboard(from, days),
    refetchInterval: 60_000,
    placeholderData: (prev) => prev,
  });

  const d = dashboard.data;

  return (
    <div className="admin-page">
      <div className="admin-page__head">
        <div>
          <h1 className="admin-page__title">Сьогодні, {longDate(todayIso())}</h1>
        </div>
        <Button variant="accent" icon={<Plus size={16} />} onClick={() => setNewOpen(true)}>
          Нове бронювання
        </Button>
      </div>

      {dashboard.isError && <ErrorNote>{errorMessage(dashboard.error)}</ErrorNote>}
      {d && (
        <div className="today">
          <div className="today__metric today__metric--main">
            <span className="today__value">{d.occupancyPercent}%</span>
            <span className="today__label">
              завантаженість, {d.occupiedRooms} з {d.totalRooms - d.outOfOrderRooms} номерів
            </span>
          </div>
          <div className="today__metric">
            <span className="today__value">{d.arrivals.length}</span>
            <span className="today__label">заїздів</span>
          </div>
          <div className="today__metric">
            <span className="today__value">{d.departures.length}</span>
            <span className="today__label">виїздів</span>
          </div>
          <div className="today__metric">
            <span className="today__value">{d.inHouseGuests}</span>
            <span className="today__label">гостей у готелі</span>
          </div>
          <div className="today__metric">
            <span className="today__value">{d.vacantCleanRooms}</span>
            <span className="today__label">вільних і готових</span>
          </div>
          <div className="today__metric">
            <span className={`today__value ${d.dirtyRooms ? 'text-berry' : ''}`}>{d.dirtyRooms}</span>
            <span className="today__label">потребують прибирання</span>
          </div>
          <div className="today__metric">
            <span className="today__value today__value--money">{money(d.revenueToday)}</span>
            <span className="today__label">надходження сьогодні</span>
          </div>
        </div>
      )}

      <section className="admin-card chess-card" aria-labelledby="chess-title">
        <div className="chess-card__head">
          <h2 id="chess-title" className="admin-card__title">
            Шахматка
          </h2>
          <div className="row">
            <Button variant="secondary" size="sm" icon={<ChevronLeft size={16} />} aria-label="Раніше" onClick={() => setFrom(addDaysIso(from, -7))} />
            <Button variant="secondary" size="sm" onClick={() => setFrom(addDaysIso(todayIso(), -2))}>
              Сьогодні
            </Button>
            <Button variant="secondary" size="sm" icon={<ChevronRight size={16} />} aria-label="Пізніше" onClick={() => setFrom(addDaysIso(from, 7))} />
            <input
              className="input input--sm"
              type="date"
              aria-label="Початкова дата"
              value={from}
              onChange={(e) => e.target.value && setFrom(e.target.value)}
            />
            <div className="segmented" role="group" aria-label="Період">
              {[14, 21, 31].map((n) => (
                <button key={n} type="button" aria-pressed={days === n} onClick={() => setDays(n)}>
                  {n} днів
                </button>
              ))}
            </div>
          </div>
        </div>
        <p className="muted small chess-card__hint">
          Натисніть на бронювання, щоб відкрити картку. Протягніть по вільних клітинках, щоб створити бронювання.
        </p>
        {chess.isPending && <Spinner />}
        {chess.isError && <ErrorNote>{errorMessage(chess.error)}</ErrorNote>}
        {chess.data && (
          <Chessboard
            data={chess.data}
            onOpenBooking={setOpenId}
            onCreate={(roomId, checkIn, checkOut) => setCreate({ roomId, checkIn, checkOut })}
          />
        )}
        <ChessLegend />
      </section>

      {d && (
        <div className="admin-grid-2">
          <MovementList title="Заїзди" empty="Сьогодні заїздів немає" items={d.arrivals} onOpen={setOpenId} kind="arrival" />
          <MovementList title="Виїзди" empty="Сьогодні виїздів немає" items={d.departures} onOpen={setOpenId} kind="departure" />
        </div>
      )}

      <BookingDrawer bookingId={openId} onClose={() => setOpenId(null)} />
      <BookingFormModal
        open={create != null || newOpen}
        preset={create ?? undefined}
        onClose={() => {
          setCreate(null);
          setNewOpen(false);
        }}
        onSaved={(b) => setOpenId(b.id)}
      />
    </div>
  );
}

function MovementList({
  title,
  empty,
  items,
  onOpen,
  kind,
}: {
  title: string;
  empty: string;
  items: Booking[];
  onOpen: (id: number) => void;
  kind: 'arrival' | 'departure';
}) {
  const today = todayIso();
  return (
    <section className="admin-card">
      <h2 className="admin-card__title">
        {title} <span className="muted">{items.length}</span>
      </h2>
      {items.length === 0 ? (
        <p className="muted">{empty}</p>
      ) : (
        <ul className="movements">
          {items.map((b) => (
            <li key={b.id}>
              <button type="button" className="movements__item" onClick={() => onOpen(b.id)}>
                <span className="plate">{b.roomNumber}</span>
                <span className="grow">
                  <span className="movements__name">
                    {b.guestFirstName} {b.guestLastName}
                  </span>
                  <span className="muted small">
                    {kind === 'arrival' && b.checkIn < today ? `Запізнення: заїзд був ${b.checkIn}` : b.code}
                  </span>
                </span>
                <Badge tone={paymentStatusTone[b.paymentStatus]}>{paymentStatusLabel[b.paymentStatus]}</Badge>
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

import { useMemo, useRef, useState, type CSSProperties } from 'react';
import clsx from 'clsx';
import { addDays, format, isWeekend, parseISO } from 'date-fns';
import { uk } from 'date-fns/locale';
import type { ChessBooking, Chessboard as ChessboardData } from '../../api/types';
import { bookingStatusLabel, housekeepingLabel, isoDate, money, shortDate } from '../../lib/format';
import { reachableEnd } from '../../lib/selection';

const CELL = 46;

interface Props {
  data: ChessboardData;
  onOpenBooking: (id: number) => void;
  onCreate: (roomId: number, checkIn: string, checkOut: string) => void;
}

/**
 * «Шахматка» — візуальна панель завантаженості номерного фонду.
 * Рядки — номери, стовпці — дні. Бронювання відображаються смугами від дня заїзду до дня виїзду
 * (зміщені на пів клітинки, як прийнято в готельних системах: виїзд до обіду, заїзд після обіду).
 * Протягування мишею по вільних клітинках створює нове бронювання.
 */
export function Chessboard({ data, onOpenBooking, onCreate }: Props) {
  const days = useMemo(() => {
    const start = parseISO(data.from);
    const count = Math.round((parseISO(data.to).getTime() - start.getTime()) / 86_400_000);
    return Array.from({ length: count }, (_, i) => addDays(start, i));
  }, [data.from, data.to]);

  const byRoom = useMemo(() => {
    const map = new Map<number, ChessBooking[]>();
    data.bookings.forEach((b) => map.set(b.roomId, [...(map.get(b.roomId) ?? []), b]));
    return map;
  }, [data.bookings]);

  const [selection, setSelection] = useState<{ roomId: number; start: number; end: number } | null>(null);
  const dragging = useRef(false);

  const todayIndex = days.findIndex((d) => isoDate(d) === data.today);

  const isBusy = (roomId: number, dayIndex: number) => {
    const day = isoDate(days[dayIndex]);
    return (byRoom.get(roomId) ?? []).some(
      (b) => b.status !== 'CHECKED_OUT' && b.checkIn <= day && b.checkOut > day,
    );
  };

  /** Останній вільний день, до якого можна протягнути виділення від start у напрямку target. */
  const reachable = (roomId: number, start: number, target: number) =>
    reachableEnd(start, target, (i) => isBusy(roomId, i) || isoDate(days[i]) < data.today);

  const cancelSelection = () => {
    dragging.current = false;
    setSelection(null);
  };

  const finishSelection = () => {
    if (!dragging.current || !selection) return;
    dragging.current = false;
    const from = Math.min(selection.start, selection.end);
    const to = Math.max(selection.start, selection.end);
    setSelection(null);
    const checkIn = isoDate(days[from]);
    if (checkIn < data.today) return;
    onCreate(selection.roomId, checkIn, isoDate(addDays(days[to], 1)));
  };

  const gridStyle = { '--cell': `${CELL}px`, '--days': days.length } as CSSProperties;

  return (
    // вихід курсора за межі або переривання жесту (прокрутка на тач-екрані) скасовує виділення
    <div className="chess" style={gridStyle} onPointerUp={finishSelection} onPointerLeave={cancelSelection} onPointerCancel={cancelSelection}>
      {/* Протягування по клітинках — лише для миші; з клавіатури бронювання створюється кнопкою «Нове бронювання»,
          а смуги бронювань — звичайні кнопки з повним описом */}
      <div className="chess__scroll" role="region" aria-label="Шахматка: завантаженість номерів за датами" tabIndex={0}>
        <div className="chess__row chess__row--head" aria-hidden>
          <div className="chess__room chess__corner">
            Номер
          </div>
          {days.map((d, i) => (
            <div
              key={i}
              className={clsx('chess__day', isWeekend(d) && 'chess__day--weekend', i === todayIndex && 'chess__day--today')}
            >
              <span className="chess__dow">{format(d, 'EEEEEE', { locale: uk })}</span>
              <span className="chess__date">{format(d, 'd')}</span>
              {(i === 0 || d.getDate() === 1) && <span className="chess__month">{format(d, 'LLL', { locale: uk })}</span>}
            </div>
          ))}
        </div>

        {data.rooms.map((room) => (
          <div key={room.id} className={clsx('chess__row', !room.active && 'chess__row--inactive')}>
            <div className="chess__room">
              <span className="chess__room-number">{room.number}</span>
              <span className="chess__room-meta">
                <span className="chess__room-cat">{room.categoryName}</span>
                <span className={`hk-dot hk-dot--${room.housekeepingStatus}`} title={housekeepingLabel[room.housekeepingStatus]}>
                  <span className="sr-only">{housekeepingLabel[room.housekeepingStatus]}</span>
                </span>
              </span>
            </div>
            <div className="chess__track">
              {days.map((d, i) => {
                const selected =
                  selection?.roomId === room.id &&
                  i >= Math.min(selection.start, selection.end) &&
                  i <= Math.max(selection.start, selection.end);
                const past = isoDate(d) < data.today;
                return (
                  <div
                    key={i}
                    aria-hidden
                    className={clsx(
                      'chess__cell',
                      isWeekend(d) && 'chess__cell--weekend',
                      i === todayIndex && 'chess__cell--today',
                      past && 'chess__cell--past',
                      selected && 'chess__cell--selected',
                    )}
                    onPointerDown={(e) => {
                      if (past || isBusy(room.id, i) || !room.active) return;
                      e.preventDefault();
                      dragging.current = true;
                      setSelection({ roomId: room.id, start: i, end: i });
                    }}
                    onPointerEnter={() => {
                      if (dragging.current && selection?.roomId === room.id) {
                        // виділення не перестрибує через зайняті дні — обрізається до найближчого з них
                        setSelection({ ...selection, end: reachable(room.id, selection.start, i) });
                      }
                    }}
                  />
                );
              })}
              {(byRoom.get(room.id) ?? []).map((b) => (
                <BookingBar key={b.id} booking={b} roomNumber={room.number} days={days} onOpen={() => onOpenBooking(b.id)} />
              ))}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

function BookingBar({
  booking: b,
  roomNumber,
  days,
  onOpen,
}: {
  booking: ChessBooking;
  roomNumber: string;
  days: Date[];
  onOpen: () => void;
}) {
  const first = isoDate(days[0]);
  const startIndex = Math.round((parseISO(b.checkIn).getTime() - parseISO(first).getTime()) / 86_400_000);
  const endIndex = Math.round((parseISO(b.checkOut).getTime() - parseISO(first).getTime()) / 86_400_000);
  const clippedStart = Math.max(startIndex, -0.5);
  const clippedEnd = Math.min(endIndex, days.length + 0.5);
  const left = (clippedStart + 0.5) * CELL + 2;
  const width = (clippedEnd - clippedStart) * CELL - 4;
  if (width <= 0) return null;
  const label = `Номер ${roomNumber}: ${b.guestName}, ${shortDate(b.checkIn)} – ${shortDate(b.checkOut)}, ${bookingStatusLabel[b.status].toLowerCase()}${
    b.balanceDue > 0 && b.status !== 'CHECKED_OUT' ? `, борг ${money(b.balanceDue)}` : ''
  }, ${b.code}`;

  return (
    <button
      type="button"
      className={clsx('chess__bar', `chess__bar--${b.status}`, b.balanceDue > 0 && b.status !== 'CHECKED_OUT' && 'chess__bar--due')}
      style={{ left, width }}
      onClick={onOpen}
      onPointerDown={(e) => e.stopPropagation()}
      title={`${b.guestName}\n${bookingStatusLabel[b.status]}\n${b.checkIn} → ${b.checkOut}\nДо сплати: ${money(b.balanceDue)}`}
      aria-label={label}
    >
      <span className="chess__bar-name">{b.guestName}</span>
    </button>
  );
}

export function ChessLegend() {
  return (
    <ul className="chess-legend" aria-label="Умовні позначення">
      <li><span className="chess-legend__swatch chess__bar--PENDING" /> Очікує оплати</li>
      <li><span className="chess-legend__swatch chess__bar--CONFIRMED" /> Підтверджено</li>
      <li><span className="chess-legend__swatch chess__bar--CHECKED_IN" /> Гість проживає</li>
      <li><span className="chess-legend__swatch chess__bar--CHECKED_OUT" /> Виїхав</li>
      <li><span className="chess-legend__swatch chess-legend__swatch--due" /> Є борг</li>
      <li><span className="hk-dot hk-dot--DIRTY" /> Брудний номер</li>
    </ul>
  );
}

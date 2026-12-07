import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Plus, Search } from 'lucide-react';
import { adminApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { BookingStatus } from '../../api/types';
import { BookingDrawer } from '../../components/admin/BookingDrawer';
import { BookingFormModal } from '../../components/admin/BookingFormModal';
import { Badge, Button, EmptyState, ErrorNote, Pagination, Spinner } from '../../components/ui';
import {
  bookingStatusLabel,
  bookingStatusTone,
  money,
  numericDate,
  paymentStatusLabel,
  paymentStatusTone,
} from '../../lib/format';

/** Список бронювань з пошуком за прізвищем, кодом, email чи телефоном та фільтрами. */
export function BookingsPage() {
  const [search, setSearch] = useState('');
  const [term, setTerm] = useState('');
  const [status, setStatus] = useState<BookingStatus | ''>('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<number | null>(null);
  const [newOpen, setNewOpen] = useState(false);

  const query = useQuery({
    queryKey: ['admin-bookings', term, status, from, to, page],
    queryFn: () =>
      adminApi.bookings({
        search: term || undefined,
        status: status || undefined,
        from: from || undefined,
        to: to || undefined,
        page,
        size: 20,
      }),
    placeholderData: (prev) => prev,
  });

  return (
    <div className="admin-page">
      <div className="admin-page__head">
        <h1 className="admin-page__title">Бронювання</h1>
        <Button variant="accent" icon={<Plus size={16} />} onClick={() => setNewOpen(true)}>
          Нове бронювання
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
          <input
            className="input"
            placeholder="Прізвище, код, email або телефон"
            aria-label="Пошук бронювань"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
        <select
          className="select"
          aria-label="Статус"
          value={status}
          onChange={(e) => {
            setStatus(e.target.value as BookingStatus | '');
            setPage(0);
          }}
        >
          <option value="">Усі статуси</option>
          {(Object.keys(bookingStatusLabel) as BookingStatus[]).map((s) => (
            <option key={s} value={s}>
              {bookingStatusLabel[s]}
            </option>
          ))}
        </select>
        <input className="input" type="date" aria-label="Проживання з" value={from} onChange={(e) => { setFrom(e.target.value); setPage(0); }} />
        <input className="input" type="date" aria-label="Проживання до" value={to} onChange={(e) => { setTo(e.target.value); setPage(0); }} />
        <Button type="submit" variant="secondary">
          Знайти
        </Button>
      </form>

      {query.isPending && <Spinner />}
      {query.isError && <ErrorNote>{errorMessage(query.error)}</ErrorNote>}
      {query.data && query.data.items.length === 0 && <EmptyState title="Бронювань не знайдено">Змініть умови пошуку.</EmptyState>}
      {query.data && query.data.items.length > 0 && (
        <>
          <div className="table-wrap">
            <table className="table table--stack">
              <thead>
                <tr>
                  <th>Код</th>
                  <th>Гість</th>
                  <th>Номер</th>
                  <th>Дати</th>
                  <th>Статус</th>
                  <th>Оплата</th>
                  <th className="right">Сума</th>
                  <th className="right">Борг</th>
                </tr>
              </thead>
              <tbody>
                {query.data.items.map((b) => (
                  <tr
                    key={b.id}
                    className="is-clickable"
                    tabIndex={0}
                    onClick={() => setOpenId(b.id)}
                    onKeyDown={(e) => e.key === 'Enter' && setOpenId(b.id)}
                  >
                    <td data-label="Код" className="mono-code">{b.code}</td>
                    <td data-label="Гість">
                      {b.guestLastName} {b.guestFirstName}
                      <div className="muted small">{b.guestPhone ?? b.guestEmail}</div>
                    </td>
                    <td data-label="Номер">{b.roomNumber}</td>
                    <td data-label="Дати" className="num">
                      {numericDate(b.checkIn)}{' – '}{numericDate(b.checkOut)}
                    </td>
                    <td data-label="Статус">
                      <Badge tone={bookingStatusTone[b.status]}>{bookingStatusLabel[b.status]}</Badge>
                    </td>
                    <td data-label="Оплата">
                      <Badge tone={paymentStatusTone[b.paymentStatus]}>{paymentStatusLabel[b.paymentStatus]}</Badge>
                    </td>
                    <td data-label="Сума" className="right num">{money(b.totalAmount)}</td>
                    <td data-label="Борг" className={`right num ${b.balanceDue > 0 ? 'text-berry' : 'muted'}`}>{b.balanceDue > 0 ? money(b.balanceDue) : '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination page={query.data.page} totalPages={query.data.totalPages} onChange={setPage} />
        </>
      )}

      <BookingDrawer bookingId={openId} onClose={() => setOpenId(null)} />
      <BookingFormModal open={newOpen} onClose={() => setNewOpen(false)} onSaved={(b) => setOpenId(b.id)} />
    </div>
  );
}

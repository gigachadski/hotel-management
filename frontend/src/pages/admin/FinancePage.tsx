import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { adminApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { PaymentMethod, PaymentType } from '../../api/types';
import { BookingDrawer } from '../../components/admin/BookingDrawer';
import { Badge, EmptyState, ErrorNote, Pagination, Spinner } from '../../components/ui';
import { dateTime, methodInline, methodLabel, money, todayIso, txStatusLabel } from '../../lib/format';

/**
 * Фінансовий контроль: зведення за період, перелік транзакцій, запити на повернення коштів
 * після скасування бронювань гостями.
 */
export function FinancePage() {
  const today = todayIso();
  const [from, setFrom] = useState(today.slice(0, 8) + '01');
  const [to, setTo] = useState(today);
  const [type, setType] = useState<PaymentType | ''>('');
  const [method, setMethod] = useState<PaymentMethod | ''>('');
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<number | null>(null);

  const summary = useQuery({ queryKey: ['finance', 'summary', from, to], queryFn: () => adminApi.financeSummary(from, to) });
  const refunds = useQuery({ queryKey: ['finance', 'refunds'], queryFn: adminApi.refundRequests });
  const tx = useQuery({
    queryKey: ['finance', 'tx', from, to, type, method, page],
    queryFn: () => adminApi.transactions({ from, to, type: type || undefined, method: method || undefined, page, size: 20 }),
    placeholderData: (prev) => prev,
  });

  const s = summary.data;

  return (
    <div className="admin-page">
      <div className="admin-page__head">
        <h1 className="admin-page__title">Фінанси</h1>
        <div className="row" role="group" aria-label="Період звіту">
          <label className="row small">
            з
            <input className="input input--sm" type="date" aria-label="Початок періоду" value={from} max={to} onChange={(e) => { setFrom(e.target.value); setPage(0); }} />
          </label>
          <label className="row small">
            по
            <input className="input input--sm" type="date" aria-label="Кінець періоду" value={to} min={from} onChange={(e) => { setTo(e.target.value); setPage(0); }} />
          </label>
        </div>
      </div>

      {summary.isError && <ErrorNote>{errorMessage(summary.error)}</ErrorNote>}
      {s && (
        <div className="today">
          <div className="today__metric today__metric--main">
            <span className="today__value today__value--money">{money(s.net)}</span>
            <span className="today__label">чисті надходження за період</span>
          </div>
          <div className="today__metric">
            <span className="today__value today__value--money">{money(s.payments)}</span>
            <span className="today__label">оплат: {s.paymentsCount}</span>
          </div>
          <div className="today__metric">
            <span className="today__value today__value--money text-berry">{money(s.refunds)}</span>
            <span className="today__label">повернень: {s.refundsCount}</span>
          </div>
          {(Object.keys(s.byMethod) as PaymentMethod[]).map((m) => (
            <div key={m} className="today__metric">
              <span className="today__value today__value--money">{money(s.byMethod[m])}</span>
              <span className="today__label">{methodInline[m]}</span>
            </div>
          ))}
        </div>
      )}

      <section className="admin-card">
        <h2 className="admin-card__title">
          Очікують повернення коштів {refunds.data && <span className="muted">{refunds.data.length}</span>}
        </h2>
        {refunds.isPending && <Spinner />}
        {refunds.isError && <ErrorNote>{errorMessage(refunds.error)}</ErrorNote>}
        {refunds.data?.length === 0 && <p className="muted">Немає скасованих оплачених бронювань, що очікують рішення.</p>}
        {refunds.data && refunds.data.length > 0 && (
          <div className="table-wrap">
            <table className="table table--stack">
              <thead>
                <tr>
                  <th>Бронювання</th>
                  <th>Гість</th>
                  <th>Скасовано</th>
                  <th className="right">Сплачено</th>
                  <th className="right">Рекомендовано повернути</th>
                </tr>
              </thead>
              <tbody>
                {refunds.data.map((b) => (
                  <tr key={b.id} className="is-clickable" tabIndex={0} onClick={() => setOpenId(b.id)} onKeyDown={(e) => e.key === 'Enter' && setOpenId(b.id)}>
                    <td data-label="Бронювання" className="mono-code">{b.code}</td>
                    <td data-label="Гість">
                      {b.guestFirstName} {b.guestLastName}
                    </td>
                    <td data-label="Скасовано" className="small">{dateTime(b.cancelledAt)}</td>
                    <td data-label="Сплачено" className="right num">{money(b.netPaid)}</td>
                    <td data-label="Повернути" className="right num">
                      <strong>{money(b.suggestedRefund)}</strong>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section className="admin-card">
        <div className="row row--between">
          <h2 className="admin-card__title">Транзакції</h2>
          <div className="row">
            <select className="select select--sm" aria-label="Тип" value={type} onChange={(e) => { setType(e.target.value as PaymentType | ''); setPage(0); }}>
              <option value="">Усі операції</option>
              <option value="PAYMENT">Оплати</option>
              <option value="REFUND">Повернення</option>
            </select>
            <select className="select select--sm" aria-label="Спосіб" value={method} onChange={(e) => { setMethod(e.target.value as PaymentMethod | ''); setPage(0); }}>
              <option value="">Усі способи</option>
              {(Object.keys(methodLabel) as PaymentMethod[]).map((m) => (
                <option key={m} value={m}>
                  {methodLabel[m]}
                </option>
              ))}
            </select>
          </div>
        </div>
        {tx.isPending && <Spinner />}
        {tx.isError && <ErrorNote>{errorMessage(tx.error)}</ErrorNote>}
        {tx.data?.items.length === 0 && <EmptyState title="Транзакцій за період немає" />}
        {tx.data && tx.data.items.length > 0 && (
          <>
            <div className="table-wrap">
              <table className="table table--stack">
                <thead>
                  <tr>
                    <th>Дата</th>
                    <th>Операція</th>
                    <th>Бронювання</th>
                    <th>Статус</th>
                    <th>Транзакція шлюзу</th>
                    <th className="right">Сума</th>
                  </tr>
                </thead>
                <tbody>
                  {tx.data.items.map((t) => (
                    <tr key={t.id} className="is-clickable" tabIndex={0} onClick={() => setOpenId(t.bookingId)} onKeyDown={(e) => e.key === 'Enter' && setOpenId(t.bookingId)}>
                      <td data-label="Дата" className="small">{dateTime(t.createdAt)}</td>
                      <td data-label="Операція">
                        {t.type === 'REFUND' ? 'Повернення' : 'Оплата'}
                        <div className="muted small">
                          {methodLabel[t.method]}
                          {t.cardLast4 && ` •••• ${t.cardLast4}`}
                        </div>
                      </td>
                      <td data-label="Бронювання">
                        <span className="mono-code">{t.bookingCode}</span>
                        <div className="muted small">
                          {t.guestName}, № {t.roomNumber}
                        </div>
                      </td>
                      <td data-label="Статус">
                        <Badge tone={t.status === 'SUCCEEDED' ? 'green' : t.status === 'PENDING' ? 'ochre' : 'grey'}>{txStatusLabel[t.status]}</Badge>
                      </td>
                      <td data-label="Транзакція" className="mono-code small">{t.transactionId ?? '—'}</td>
                      <td data-label="Сума" className={`right num ${t.type === 'REFUND' ? 'text-berry' : ''}`}>
                        {t.type === 'REFUND' ? '−' : ''}
                        {money(t.amount)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={tx.data.page} totalPages={tx.data.totalPages} onChange={setPage} />
          </>
        )}
      </section>

      <BookingDrawer bookingId={openId} onClose={() => setOpenId(null)} />
    </div>
  );
}

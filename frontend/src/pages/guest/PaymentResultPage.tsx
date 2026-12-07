import { Link, useSearchParams } from 'react-router';
import { useQuery } from '@tanstack/react-query';
import { CircleCheck, CircleX } from 'lucide-react';
import { bookingApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import { Button, ErrorNote, Spinner } from '../../components/ui';
import { money } from '../../lib/format';

/**
 * Результат оплати після повернення з платіжного шлюзу. Статус підтверджується сервером
 * (webhook або звірка зі шлюзом), а не параметрами адреси.
 */
export function PaymentResultPage() {
  const [params] = useSearchParams();
  const paymentId = params.get('payment') ?? '';

  const status = useQuery({
    queryKey: ['payment-status', paymentId],
    queryFn: () => bookingApi.paymentStatus(paymentId),
    enabled: Boolean(paymentId),
    refetchInterval: (q) => (q.state.data?.status === 'PENDING' && q.state.dataUpdateCount < 15 ? 2000 : false),
  });

  if (!paymentId) return <div className="container page"><ErrorNote>Не вказано платіж.</ErrorNote></div>;
  if (status.isPending) return <div className="container page"><Spinner label="Перевіряємо статус оплати…" /></div>;
  if (status.isError) return <div className="container page"><ErrorNote>{errorMessage(status.error)}</ErrorNote></div>;

  const s = status.data;
  const bookingLink = `/account/bookings/${s.bookingId}`;

  return (
    <div className="container page">
      <div className="result panel">
        {s.status === 'SUCCEEDED' && (
          <>
            <CircleCheck className="result__icon result__icon--ok" size={56} aria-hidden />
            <h1 className="result__title">Оплату отримано</h1>
            <p className="muted">
              Бронювання <strong>{s.bookingCode}</strong> оплачено на суму {money(s.amount)}. Ваучер на проживання
              надіслано на вашу електронну пошту.
            </p>
            <Link to={bookingLink} className="btn btn--primary btn--lg">
              Переглянути бронювання
            </Link>
          </>
        )}
        {(s.status === 'FAILED' || s.status === 'CANCELLED') && (
          <>
            <CircleX className="result__icon result__icon--fail" size={56} aria-hidden />
            <h1 className="result__title">Оплата не пройшла</h1>
            <p className="muted">{s.failureReason ?? 'Платіжна система відхилила транзакцію.'} Кошти не списано.</p>
            <Link to={bookingLink} className="btn btn--accent btn--lg">
              Спробувати ще раз
            </Link>
          </>
        )}
        {s.status === 'PENDING' && (
          <>
            <Spinner label="Очікуємо підтвердження від платіжної системи…" />
            <Button variant="secondary" onClick={() => status.refetch()}>
              Оновити статус
            </Button>
          </>
        )}
      </div>
    </div>
  );
}

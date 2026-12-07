import { useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft } from 'lucide-react';
import { bookingApi, publicApi } from '../../api/endpoints';
import { errorCode, errorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthProvider';
import { Button, DefinitionRow, ErrorNote, Field, InfoNote, RoomImage, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';
import { days, guestsLabel, longDate, money, nights } from '../../lib/format';
import { useHotel } from '../../lib/useHotel';

/**
 * Оформлення бронювання (UC-03): перевірка контактних даних з профілю, автоматичний розрахунок
 * вартості (UC-11) та підтвердження. Перетин дат повторно перевіряється сервером у транзакції.
 */
export function BookRoomPage() {
  const { roomId } = useParams();
  const id = Number(roomId);
  const [params] = useSearchParams();
  const checkIn = params.get('checkIn') ?? '';
  const checkOut = params.get('checkOut') ?? '';
  const guests = Number(params.get('guests')) || 1;
  const { user } = useAuth();
  const { data: hotel } = useHotel();
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [notes, setNotes] = useState('');
  const [agree, setAgree] = useState(false);

  const room = useQuery({ queryKey: ['room', id], queryFn: () => publicApi.room(id) });
  const quote = useQuery({
    queryKey: ['quote', id, checkIn, checkOut, guests],
    queryFn: () => publicApi.quote(id, checkIn, checkOut, guests),
    enabled: Boolean(checkIn && checkOut),
  });

  const create = useMutation({
    mutationFn: () => bookingApi.create({ roomId: id, checkIn, checkOut, guests, notes: notes.trim() || undefined }),
    onSuccess: (booking) => {
      queryClient.invalidateQueries({ queryKey: ['my-bookings'] });
      queryClient.invalidateQueries({ queryKey: ['room-busy', id] });
      queryClient.invalidateQueries({ queryKey: ['quote'] });
      queryClient.invalidateQueries({ queryKey: ['search'] });
      toast.success(`Бронювання ${booking.code} створено`);
      navigate(`/account/bookings/${booking.id}`, { replace: true });
    },
  });

  if (!checkIn || !checkOut) {
    return (
      <div className="container page">
        <ErrorNote>Не вказано дати проживання.</ErrorNote>
        <Link to={`/rooms/${id}`}>Обрати дати</Link>
      </div>
    );
  }
  if (room.isPending || quote.isPending) return <div className="container page"><Spinner /></div>;
  if (room.isError || quote.isError) {
    return (
      <div className="container page">
        <ErrorNote>{errorMessage(room.error ?? quote.error)}</ErrorNote>
        <Link to={`/rooms/${id}`}>Повернутися до номера</Link>
      </div>
    );
  }
  const q = quote.data.quote;
  const conflict = create.isError && errorCode(create.error) === 'ROOM_NOT_AVAILABLE';

  return (
    <div className="container page">
      <Link to={`/rooms/${id}?checkIn=${checkIn}&checkOut=${checkOut}&guests=${guests}`} className="back-link">
        <ArrowLeft size={16} aria-hidden /> Назад до номера
      </Link>
      <h1 className="page-title">Підтвердження бронювання</h1>

      <div className="checkout">
        <div className="stack">
          <section className="panel checkout__room">
            <div className="checkout__thumb">
              <RoomImage src={room.data.photos[0]?.url} alt="" />
            </div>
            <div>
              <span className="plate">№ {room.data.number}</span>
              <h2 className="checkout__room-name">{room.data.name}</h2>
              <p className="muted">{room.data.categoryName}</p>
            </div>
          </section>

          <section className="panel">
            <h2 className="panel__title">Проживання</h2>
            <dl className="def-list">
              <DefinitionRow label="Заїзд">
                {longDate(checkIn)}, з {hotel?.checkInTime}
              </DefinitionRow>
              <DefinitionRow label="Виїзд">
                {longDate(checkOut)}, до {hotel?.checkOutTime}
              </DefinitionRow>
              <DefinitionRow label="Тривалість">{nights(q.nights)}</DefinitionRow>
              <DefinitionRow label="Гості">{guestsLabel(guests)}</DefinitionRow>
            </dl>
          </section>

          <section className="panel">
            <div className="row row--between">
              <h2 className="panel__title">Контактні дані</h2>
              <Link to="/account/profile">Змінити в профілі</Link>
            </div>
            <dl className="def-list">
              <DefinitionRow label="Гість">{user?.fullName}</DefinitionRow>
              <DefinitionRow label="Електронна пошта">{user?.email}</DefinitionRow>
              <DefinitionRow label="Телефон">{user?.phone ?? '—'}</DefinitionRow>
            </dl>
            <Field label="Побажання до проживання" hint="Наприклад, пізній заїзд або дитяче ліжечко" className="mt">
              {(p) => (
                <textarea
                  {...p}
                  className="textarea"
                  maxLength={1000}
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                />
              )}
            </Field>
          </section>
        </div>

        <aside className="panel checkout__total">
          <h2 className="panel__title">Вартість</h2>
          <dl className="def-list">
            <DefinitionRow label={`${money(q.pricePerNight)} × ${nights(q.nights)}`}>{money(q.accommodationAmount)}</DefinitionRow>
            <DefinitionRow label="Туристичний збір">{money(q.taxAmount)}</DefinitionRow>
            <DefinitionRow label="До сплати" strong>
              {money(q.totalAmount)}
            </DefinitionRow>
          </dl>
          {!quote.data.available && !create.isSuccess && (
            <ErrorNote>Номер щойно забронювали на ці дати. Оберіть інші дати або номер.</ErrorNote>
          )}
          {create.isError && (
            <ErrorNote>
              {errorMessage(create.error)}{' '}
              {conflict && <Link to={`/?checkIn=${checkIn}&checkOut=${checkOut}&guests=${guests}`}>Знайти інший номер</Link>}
            </ErrorNote>
          )}
          <label className="checkbox">
            <input type="checkbox" checked={agree} onChange={(e) => setAgree(e.target.checked)} />
            <span>
              Погоджуюся з умовами: безкоштовне скасування за {days(hotel?.freeCancellationDays ?? 0)} до заїзду, пізніше
              повертається {hotel?.lateCancellationRefundPercent}% вартості.
            </span>
          </label>
          <Button
            variant="accent"
            size="lg"
            block
            loading={create.isPending}
            disabled={!agree || !quote.data.available}
            onClick={() => create.mutate()}
          >
            Підтвердити бронювання
          </Button>
          <InfoNote>
            Після підтвердження номер утримується {hotel?.unpaidHoldMinutes} хв — за цей час оплатіть бронювання онлайн.
          </InfoNote>
        </aside>
      </div>
    </div>
  );
}

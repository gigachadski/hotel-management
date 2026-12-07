import { useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, BedDouble, Building2, Check, Maximize2, Users } from 'lucide-react';
import { publicApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthProvider';
import { Button, DefinitionRow, ErrorNote, Field, InfoNote, RoomImage, Spinner } from '../../components/ui';
import { addDaysIso, bedsLabel, capacityLabel, guestsLabel, money, nights, shortDate, todayIso } from '../../lib/format';

/** Детальна інформація про номер: фотографії, зручності, розрахунок вартості та перехід до бронювання. */
export function RoomPage() {
  const { id } = useParams();
  const roomId = Number(id);
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const { user } = useAuth();
  const today = todayIso();

  const [checkIn, setCheckIn] = useState(params.get('checkIn') ?? today);
  const [checkOut, setCheckOut] = useState(params.get('checkOut') ?? addDaysIso(params.get('checkIn') ?? today, 1));
  const [guests, setGuests] = useState(Number(params.get('guests')) || 1);
  const [photo, setPhoto] = useState(0);

  const validId = Number.isInteger(roomId) && roomId > 0;
  const room = useQuery({ queryKey: ['room', roomId], queryFn: () => publicApi.room(roomId), enabled: validId });
  const busy = useQuery({ queryKey: ['room-busy', roomId], queryFn: () => publicApi.busy(roomId), enabled: validId });
  // кількість гостей з URL може перевищувати місткість номера
  if (room.data && guests > room.data.capacity) setGuests(room.data.capacity);
  const datesValid = checkIn >= today && checkOut > checkIn;
  const quote = useQuery({
    queryKey: ['quote', roomId, checkIn, checkOut, guests],
    queryFn: () => publicApi.quote(roomId, checkIn, checkOut, guests),
    enabled: datesValid && Boolean(room.data) && guests <= (room.data?.capacity ?? 0),
  });

  if (!validId) {
    return (
      <div className="container page">
        <ErrorNote>Номер не знайдено</ErrorNote>
      </div>
    );
  }
  if (room.isPending) return <div className="container page"><Spinner /></div>;
  if (room.isError) {
    return (
      <div className="container page">
        <ErrorNote>{errorMessage(room.error, 'Номер не знайдено')}</ErrorNote>
      </div>
    );
  }
  const r = room.data;
  const bookPath = `/book/${r.id}?checkIn=${checkIn}&checkOut=${checkOut}&guests=${guests}`;

  return (
    <div className="container page room-page">
      <Link to="/" className="back-link">
        <ArrowLeft size={16} aria-hidden /> До всіх номерів
      </Link>

      <div className="room-page__layout">
        <div className="room-page__main">
          <div className="gallery">
            <div className="gallery__main">
              <RoomImage src={r.photos[photo]?.url} alt={`${r.name}, фото ${photo + 1}`} />
            </div>
            {r.photos.length > 1 && (
              <div className="gallery__thumbs" role="group" aria-label="Фото номера">
                {r.photos.map((p, i) => (
                  <button
                    key={p.id}
                    type="button"
                    aria-pressed={i === photo}
                    className={`gallery__thumb ${i === photo ? 'gallery__thumb--active' : ''}`}
                    onClick={() => setPhoto(i)}
                    aria-label={`Показати фото ${i + 1}`}
                  >
                    <img src={p.url} alt="" />
                  </button>
                ))}
              </div>
            )}
          </div>

          <div className="room-page__intro">
            <div className="room-row__plate">
              <span className="plate plate--lg">№ {r.number}</span>
              <span className="muted">{r.categoryName}</span>
            </div>
            <h1 className="room-page__title">{r.name}</h1>
            <ul className="room-row__facts">
              <li>
                <Users size={16} aria-hidden /> {capacityLabel(r.capacity)}
              </li>
              <li>
                <BedDouble size={16} aria-hidden /> {bedsLabel(r.beds)}
              </li>
              {r.areaSqm && (
                <li>
                  <Maximize2 size={15} aria-hidden /> {r.areaSqm} м²
                </li>
              )}
              <li>
                <Building2 size={16} aria-hidden /> {r.floor} поверх
              </li>
            </ul>
            {r.description && <p className="room-page__text">{r.description}</p>}
          </div>

          {r.amenities.length > 0 && (
            <section aria-labelledby="amenities">
              <h2 id="amenities" className="section-title">
                Зручності
              </h2>
              <ul className="amenities">
                {r.amenities.map((a) => (
                  <li key={a}>
                    <Check size={16} aria-hidden /> {a}
                  </li>
                ))}
              </ul>
            </section>
          )}
        </div>

        <aside className="booking-card" aria-labelledby="booking-card-title">
          <p className="booking-card__price">
            <span className="booking-card__amount">{money(r.pricePerNight)}</span> <span className="muted">за ніч</span>
          </p>
          <h2 id="booking-card-title" className="sr-only">
            Бронювання номера
          </h2>
          <div className="booking-card__fields">
            <Field label="Заїзд" error={checkIn < today ? 'Дата в минулому' : undefined}>
              {(p) => (
                <input
                  {...p}
                  className="input"
                  type="date"
                  min={today}
                  value={checkIn}
                  onChange={(e) => {
                    setCheckIn(e.target.value);
                    if (e.target.value && checkOut <= e.target.value) setCheckOut(addDaysIso(e.target.value, 1));
                  }}
                />
              )}
            </Field>
            <Field label="Виїзд" error={checkOut <= checkIn ? 'Виїзд має бути пізніше за заїзд' : undefined}>
              {(p) => (
                <input
                  {...p}
                  className="input"
                  type="date"
                  min={addDaysIso(checkIn || today, 1)}
                  value={checkOut}
                  onChange={(e) => setCheckOut(e.target.value)}
                />
              )}
            </Field>
            <Field label="Гості" className="span-2">
              {(p) => (
                <select {...p} className="select" value={guests} onChange={(e) => setGuests(Number(e.target.value))}>
                  {Array.from({ length: r.capacity }, (_, i) => i + 1).map((n) => (
                    <option key={n} value={n}>
                      {guestsLabel(n)}
                    </option>
                  ))}
                </select>
              )}
            </Field>
          </div>

          {quote.isFetching && <Spinner label="Розраховуємо вартість…" />}
          {quote.isError && <ErrorNote>{errorMessage(quote.error)}</ErrorNote>}
          {quote.data && !quote.isFetching && (
            <>
              <dl className="def-list">
                <DefinitionRow label={`${money(quote.data.quote.pricePerNight)} × ${nights(quote.data.quote.nights)}`}>
                  {money(quote.data.quote.accommodationAmount)}
                </DefinitionRow>
                <DefinitionRow label="Туристичний збір">{money(quote.data.quote.taxAmount)}</DefinitionRow>
                <DefinitionRow label="Разом" strong>
                  {money(quote.data.quote.totalAmount)}
                </DefinitionRow>
              </dl>
              {!quote.data.available && (
                <ErrorNote>Номер зайнятий на ці дати. Оберіть інші дати або інший номер.</ErrorNote>
              )}
            </>
          )}

          <Button
            variant="accent"
            size="lg"
            block
            disabled={!datesValid || !quote.data?.available || (user != null && user.role !== 'GUEST')}
            onClick={() => navigate(user ? bookPath : '/login', user ? undefined : { state: { from: bookPath } })}
          >
            Забронювати
          </Button>
          {!user && <InfoNote>Для бронювання потрібно увійти або зареєструватися — це займе хвилину.</InfoNote>}
          {user && user.role !== 'GUEST' && (
            <InfoNote tone="warning">Бронювання онлайн доступне лише для облікових записів гостей.</InfoNote>
          )}

          {busy.data && busy.data.length > 0 && (
            <div className="busy">
              <p className="busy__title">Вже заброньовані дати</p>
              <ul>
                {busy.data.slice(0, 8).map((b) => (
                  <li key={b.checkIn}>
                    {shortDate(b.checkIn)} – {shortDate(b.checkOut)}
                  </li>
                ))}
              </ul>
            </div>
          )}
        </aside>
      </div>
    </div>
  );
}

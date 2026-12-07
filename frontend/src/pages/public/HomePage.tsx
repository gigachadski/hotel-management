import { useMemo, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router';
import { useQuery } from '@tanstack/react-query';
import { BedDouble, Maximize2, SlidersHorizontal, Users } from 'lucide-react';
import { publicApi, type SearchParams } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { RoomOffer } from '../../api/types';
import { Button, EmptyState, ErrorNote, Field, RoomImage, Spinner } from '../../components/ui';
import {
  addDaysIso,
  bedsLabel,
  capacityLabel,
  days,
  guestsLabel,
  money,
  nights,
  nightsBetween,
  shortDate,
  stayRange,
  todayIso,
} from '../../lib/format';
import { useHotel } from '../../lib/useHotel';

/** Головна сторінка гостя: інформація про готель, пошук і фільтрація номерів (ТЗ 4.1.2.4). */
export function HomePage() {
  const [params, setParams] = useSearchParams();
  const { data: hotel } = useHotel();
  const { data: categories = [] } = useQuery({ queryKey: ['categories'], queryFn: publicApi.categories });

  const search: SearchParams = useMemo(
    () => ({
      checkIn: params.get('checkIn') ?? undefined,
      checkOut: params.get('checkOut') ?? undefined,
      guests: positive(params.get('guests')) ?? 1,
      // параметри з URL користувач може змінити вручну — некоректні значення відкидаємо
      categoryIds: params.get('cats')?.split(',').map(Number).filter((n) => Number.isInteger(n) && n > 0) ?? [],
      minPrice: positive(params.get('min')),
      maxPrice: positive(params.get('max')),
      minBeds: positive(params.get('beds')),
      sort: params.get('sort') ?? undefined,
    }),
    [params],
  );

  const results = useQuery({
    queryKey: ['search', search],
    queryFn: () => publicApi.search(search),
    placeholderData: (prev) => prev,
  });

  const update = (patch: Record<string, string | undefined>) => {
    const next = new URLSearchParams(params);
    Object.entries(patch).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, v)));
    setParams(next, { replace: true });
  };

  const hasDates = Boolean(search.checkIn && search.checkOut);
  const [filtersOpen, setFiltersOpen] = useState(false);

  return (
    <>
      <section className="hero">
        <div className="container hero__inner">
          <h1 className="hero__title">{hotel?.name?.replace(/^Готель\s*/, '') ?? '«Калина»'}</h1>
          <p className="hero__lead">{hotel?.description}</p>
          <dl className="hero__facts">
            <div>
              <dt>Адреса</dt>
              <dd>{hotel?.address}</dd>
            </div>
            <div>
              <dt>Заселення</dt>
              <dd>з {hotel?.checkInTime}</dd>
            </div>
            <div>
              <dt>Виселення</dt>
              <dd>до {hotel?.checkOutTime}</dd>
            </div>
          </dl>
        </div>
      </section>

      <div className="container">
        <SearchBar
          key={`${search.checkIn}|${search.checkOut}|${search.guests}`}
          initial={search}
          onSearch={(checkIn, checkOut, guests) =>
            update({ checkIn, checkOut, guests: String(guests) })
          }
          onClear={() => update({ checkIn: undefined, checkOut: undefined })}
        />
      </div>

      <section className="container results" id="rooms" aria-labelledby="results-title">
        <div className="results__head">
          <div>
            <h2 id="results-title" className="results__title">
              {hasDates ? 'Вільні номери' : 'Наші номери'}
            </h2>
            <p className="muted">
              {hasDates
                ? `${stayRange(search.checkIn!, search.checkOut!)}, ${nights(nightsBetween(search.checkIn!, search.checkOut!))}, ${guestsLabel(search.guests ?? 1)}`
                : 'Оберіть дати заїзду та виїзду, щоб побачити доступність і повну вартість'}
            </p>
          </div>
          <div className="row">
            <label className="sr-only" htmlFor="sort">
              Сортування
            </label>
            <select
              id="sort"
              className="select select--inline"
              value={search.sort ?? 'price_asc'}
              onChange={(e) => update({ sort: e.target.value === 'price_asc' ? undefined : e.target.value })}
            >
              <option value="price_asc">Спочатку дешевші</option>
              <option value="price_desc">Спочатку дорожчі</option>
              <option value="capacity">За місткістю</option>
            </select>
            <Button
              variant="secondary"
              className="results__filters-toggle"
              icon={<SlidersHorizontal size={16} />}
              aria-expanded={filtersOpen}
              onClick={() => setFiltersOpen((v) => !v)}
            >
              Фільтри
            </Button>
          </div>
        </div>

        <div className="results__layout">
          <aside className={`filters ${filtersOpen ? 'filters--open' : ''}`} aria-label="Фільтри">
            <fieldset className="filters__group">
              <legend>Категорія</legend>
              {categories.map((c) => {
                const checked = search.categoryIds?.includes(c.id) ?? false;
                return (
                  <label key={c.id} className="checkbox">
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() => {
                        const ids = checked
                          ? search.categoryIds!.filter((id) => id !== c.id)
                          : [...(search.categoryIds ?? []), c.id];
                        update({ cats: ids.join(',') });
                      }}
                    />
                    <span>{c.name}</span>
                  </label>
                );
              })}
            </fieldset>
            <fieldset className="filters__group">
              <legend>Ціна за ніч, грн</legend>
              <div className="filters__range">
                <input
                  className="input"
                  type="number"
                  min={0}
                  step={100}
                  placeholder="від"
                  aria-label="Мінімальна ціна"
                  key={`min-${search.minPrice ?? ''}`}
                  defaultValue={search.minPrice}
                  onBlur={(e) => update({ min: e.target.value || undefined })}
                />
                <input
                  className="input"
                  type="number"
                  min={0}
                  step={100}
                  placeholder="до"
                  aria-label="Максимальна ціна"
                  key={`max-${search.maxPrice ?? ''}`}
                  defaultValue={search.maxPrice}
                  onBlur={(e) => update({ max: e.target.value || undefined })}
                />
              </div>
            </fieldset>
            <fieldset className="filters__group">
              <legend>Спальних місць, не менше</legend>
              <div className="segmented">
                {[undefined, 1, 2, 3, 4].map((n) => (
                  <button
                    key={n ?? 'any'}
                    type="button"
                    aria-pressed={search.minBeds === n}
                    onClick={() => update({ beds: n ? String(n) : undefined })}
                  >
                    {n ?? 'Будь-яка'}
                  </button>
                ))}
              </div>
            </fieldset>
            <Button
              variant="ghost"
              size="sm"
              onClick={() => update({ cats: undefined, min: undefined, max: undefined, beds: undefined })}
            >
              Скинути фільтри
            </Button>
          </aside>

          <div className="results__list">
            <p className="sr-only" role="status">
              {results.data && !results.isFetching ? `Знайдено номерів: ${results.data.rooms.length}` : ''}
            </p>
            {results.isPending && <Spinner label="Шукаємо номери…" />}
            {results.isError && <ErrorNote>{errorMessage(results.error)}</ErrorNote>}
            {results.data && results.data.rooms.length === 0 && (
              <EmptyState title="Немає вільних номерів за цими умовами">
                {results.data.suggestions.length > 0 ? (
                  <>
                    <p>Найближчі дати з вільними номерами:</p>
                    <div className="suggestions">
                      {results.data.suggestions.map((s) => (
                        <button
                          key={s.checkIn}
                          type="button"
                          className="suggestion"
                          onClick={() => update({ checkIn: s.checkIn, checkOut: s.checkOut })}
                        >
                          <strong>
                            {shortDate(s.checkIn)} – {shortDate(s.checkOut)}
                          </strong>
                          <span>вільно номерів: {s.availableRooms}</span>
                        </button>
                      ))}
                    </div>
                  </>
                ) : (
                  <p>Спробуйте змінити дати, кількість гостей або послабити фільтри.</p>
                )}
              </EmptyState>
            )}
            {results.data?.rooms.map((offer) => (
              <RoomRow key={offer.room.id} offer={offer} guests={search.guests ?? 1} />
            ))}
          </div>
        </div>
      </section>

      {hotel && (
        <section className="container policies" aria-labelledby="policies-title">
          <h2 id="policies-title" className="policies__title">
            Перед бронюванням
          </h2>
          <div className="policies__grid">
            <div>
              <h3>Оплата</h3>
              <p>
                Онлайн-бронювання утримує номер {hotel.unpaidHoldMinutes} хвилин до оплати. Після оплати ви отримаєте
                ваучер на електронну пошту.
              </p>
            </div>
            <div>
              <h3>Скасування</h3>
              <p>
                Безкоштовне скасування — не пізніше ніж за {days(hotel.freeCancellationDays)} до заїзду. Пізніше
                повертаємо {hotel.lateCancellationRefundPercent}% вартості.
              </p>
            </div>
            <div>
              <h3>Туристичний збір</h3>
              <p>
                {money(hotel.touristTaxPerGuestNight)} за кожного гостя за ніч, уже включено в підсумкову суму. Збір
                сплачують і громадяни України (ст. 268 Податкового кодексу). Пільговикам, зокрема особам з інвалідністю,
                ветеранам війни та гостям у відрядженні, рецепція повертає збір після пред'явлення документа.
              </p>
            </div>
          </div>
        </section>
      )}
    </>
  );
}

function SearchBar({
  initial,
  onSearch,
  onClear,
}: {
  initial: SearchParams;
  onSearch: (checkIn: string, checkOut: string, guests: number) => void;
  onClear: () => void;
}) {
  const today = todayIso();
  const [checkIn, setCheckIn] = useState(initial.checkIn ?? today);
  const [checkOut, setCheckOut] = useState(initial.checkOut ?? addDaysIso(today, 1));
  const [guests, setGuests] = useState(initial.guests ?? 1);
  const [error, setError] = useState<{ checkIn?: string; checkOut?: string }>({});

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const errs: { checkIn?: string; checkOut?: string } = {};
    if (!checkIn) errs.checkIn = 'Вкажіть дату заїзду';
    else if (checkIn < today) errs.checkIn = 'Дата заїзду не може бути в минулому';
    if (!checkOut) errs.checkOut = 'Вкажіть дату виїзду';
    else if (checkIn && checkOut <= checkIn) errs.checkOut = 'Виїзд має бути пізніше за заїзд';
    setError(errs);
    if (Object.keys(errs).length === 0) onSearch(checkIn, checkOut, guests);
  };

  return (
    <form className="search-bar" onSubmit={submit} noValidate aria-label="Пошук номерів">
      <Field label="Заїзд" error={error.checkIn}>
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
      <Field label="Виїзд" error={error.checkOut}>
        {(p) => (
          <input
            {...p}
            className="input"
            type="date"
            min={checkIn ? addDaysIso(checkIn, 1) : today}
            value={checkOut}
            onChange={(e) => setCheckOut(e.target.value)}
          />
        )}
      </Field>
      <Field label="Гості">
        {(p) => (
          <select {...p} className="select" value={guests} onChange={(e) => setGuests(Number(e.target.value))}>
            {[1, 2, 3, 4, 5, 6].map((n) => (
              <option key={n} value={n}>
                {guestsLabel(n)}
              </option>
            ))}
          </select>
        )}
      </Field>
      <div className="search-bar__actions">
        <Button type="submit" variant="accent" size="lg">
          Знайти номери
        </Button>
        {initial.checkIn && (
          <button type="button" className="link-btn" onClick={onClear}>
            Показати всі номери
          </button>
        )}
      </div>
    </form>
  );
}

function RoomRow({ offer, guests }: { offer: RoomOffer; guests: number }) {
  const { room, quote } = offer;
  const detailsLink = quote
    ? `/rooms/${room.id}?checkIn=${quote.checkIn}&checkOut=${quote.checkOut}&guests=${guests}`
    : `/rooms/${room.id}`;
  const bookLink = quote
    ? `/book/${room.id}?checkIn=${quote.checkIn}&checkOut=${quote.checkOut}&guests=${guests}`
    : detailsLink;

  return (
    <article className="room-row">
      <Link to={detailsLink} className="room-row__media" tabIndex={-1} aria-hidden>
        <RoomImage src={room.photos[0]?.url} alt="" />
      </Link>
      <div className="room-row__body">
        <div className="room-row__plate">
          <span className="plate">№ {room.number}</span>
          <span className="muted">{room.categoryName}</span>
        </div>
        <h3 className="room-row__name">
          <Link to={detailsLink}>{room.name}</Link>
        </h3>
        <ul className="room-row__facts">
          <li>
            <Users size={16} aria-hidden /> {capacityLabel(room.capacity)}
          </li>
          <li>
            <BedDouble size={16} aria-hidden /> {bedsLabel(room.beds)}
          </li>
          {room.areaSqm && (
            <li>
              <Maximize2 size={15} aria-hidden /> {room.areaSqm} м²
            </li>
          )}
        </ul>
        <p className="room-row__amenities">{room.amenities.slice(0, 5).join(', ')}</p>
      </div>
      <div className="room-row__price">
        <p className="room-row__night">
          <span className="room-row__amount">{money(room.pricePerNight)}</span>
          <span className="muted"> за ніч</span>
        </p>
        {quote && (
          <p className="room-row__total">
            {money(quote.totalAmount)} за {nights(quote.nights)}
            <span className="muted"> з туристичним збором</span>
          </p>
        )}
        <Link to={bookLink} className={`btn btn--md ${quote ? 'btn--accent' : 'btn--secondary'}`}>
          {quote ? 'Забронювати' : 'Обрати дати'}
        </Link>
      </div>
    </article>
  );
}

/** Додатне число з параметра URL або undefined. */
function positive(value: string | null): number | undefined {
  const n = Number(value);
  return value && Number.isFinite(n) && n > 0 ? n : undefined;
}

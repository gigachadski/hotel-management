import type { Booking } from '../api/types';
import { money, nights } from '../lib/format';
import { DefinitionRow } from './ui';

/** Фінансовий розрахунок бронювання. */
export function BookingSummary({ booking }: { booking: Booking }) {
  return (
    <dl className="def-list">
      <DefinitionRow label={`${money(booking.pricePerNight)} × ${nights(booking.nights)}`}>
        {money(booking.accommodationAmount)}
      </DefinitionRow>
      <DefinitionRow label="Туристичний збір">{money(booking.taxAmount)}</DefinitionRow>
      <DefinitionRow label="Разом" strong>
        {money(booking.totalAmount)}
      </DefinitionRow>
      {booking.paidAmount > 0 && <DefinitionRow label="Сплачено">{money(booking.paidAmount)}</DefinitionRow>}
      {booking.refundedAmount > 0 && <DefinitionRow label="Повернено">{money(booking.refundedAmount)}</DefinitionRow>}
      {booking.balanceDue > 0 && (
        <DefinitionRow label="До сплати">
          <strong className="text-berry">{money(booking.balanceDue)}</strong>
        </DefinitionRow>
      )}
    </dl>
  );
}

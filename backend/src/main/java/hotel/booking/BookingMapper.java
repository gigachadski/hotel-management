package hotel.booking;

import org.springframework.stereotype.Component;
import hotel.booking.BookingDtos.BookingDto;
import hotel.config.AppProperties;
import hotel.room.Room;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Перетворення бронювання на DTO з обчисленими полями (залишок, доступні дії, рекомендована сума повернення).
 */
@Component
public class BookingMapper {

    private final AppProperties properties;
    private final Clock clock;

    public BookingMapper(AppProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public BookingDto toDto(Booking b) {
        Room room = b.getRoom();
        String photo = room.getPhotos().isEmpty() ? null : room.getPhotos().getFirst().getUrl();
        return new BookingDto(
                b.getId(), b.getCode(), b.getStatus(), b.getPaymentStatus(), b.getSource(),
                room.getId(), room.getNumber(), room.getName(), room.getCategory().getName(), photo,
                b.getGuest() == null ? null : b.getGuest().getId(),
                b.getGuestFirstName(), b.getGuestLastName(), b.getGuestEmail(), b.getGuestPhone(),
                b.getGuestsCount(), b.getCheckIn(), b.getCheckOut(), b.getNights(),
                b.getPricePerNight(), b.getAccommodationAmount(), b.getTaxAmount(), b.getTotalAmount(),
                b.getPaidAmount(), b.getRefundedAmount(), b.getNetPaid(), b.getBalanceDue(),
                b.getRefundable(), b.isRefundRequested(), suggestedRefund(b),
                b.getNotes(), b.getCancellationReason(), b.getHoldExpiresAt(),
                b.getCheckedInAt(), b.getCheckedOutAt(), b.getCancelledAt(), b.getCreatedAt(),
                canGuestCancel(b), canPay(b));
    }

    /** Гість може скасувати майбутнє бронювання, якщо ще не заселився. */
    public boolean canGuestCancel(Booking b) {
        return (b.getStatus() == BookingStatus.PENDING || b.getStatus() == BookingStatus.CONFIRMED)
                && !b.getCheckIn().isBefore(LocalDate.now(clock));
    }

    public boolean canPay(Booking b) {
        if (b.getStatus() != BookingStatus.PENDING && b.getStatus() != BookingStatus.CONFIRMED) {
            return false;
        }
        if (b.getStatus() == BookingStatus.PENDING && b.getHoldExpiresAt() != null
                && b.getHoldExpiresAt().isBefore(Instant.now(clock))) {
            return false;
        }
        return b.getBalanceDue().signum() > 0;
    }

    /**
     * Рекомендована сума повернення згідно з політикою скасування:
     * повне повернення, якщо скасовано не пізніше ніж за N днів до заїзду, інакше — відсоток від оплати.
     */
    public BigDecimal suggestedRefund(Booking b) {
        BigDecimal refundable = b.getRefundable();
        if (refundable.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        if (b.getStatus() != BookingStatus.CANCELLED || b.getCancelledAt() == null) {
            return refundable;
        }
        LocalDate cancelledOn = LocalDate.ofInstant(b.getCancelledAt(), clock.getZone());
        long daysBefore = ChronoUnit.DAYS.between(cancelledOn, b.getCheckIn());
        if (daysBefore >= properties.booking().freeCancellationDays()) {
            return refundable;
        }
        return refundable.multiply(BigDecimal.valueOf(properties.booking().lateCancellationRefundPercent()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
}

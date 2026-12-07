package hotel.booking;

import org.springframework.stereotype.Service;
import hotel.config.AppProperties;
import hotel.room.Room;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Автоматичний розрахунок вартості проживання (UC-11, FR-15):
 * кількість ночей × тариф номера + туристичний збір (за кожного гостя за кожну ніч).
 */
@Service
public class PricingService {

    private final AppProperties properties;

    public PricingService(AppProperties properties) {
        this.properties = properties;
    }

    /**
     * Результат розрахунку вартості.
     */
    public record Quote(LocalDate checkIn, LocalDate checkOut, int nights, int guests, BigDecimal pricePerNight,
                        BigDecimal accommodationAmount, BigDecimal taxAmount, BigDecimal totalAmount, String currency) {
    }

    public Quote quote(Room room, LocalDate checkIn, LocalDate checkOut, int guests) {
        return quote(room.getPricePerNight(), checkIn, checkOut, guests);
    }

    public Quote quote(BigDecimal pricePerNight, LocalDate checkIn, LocalDate checkOut, int guests) {
        int nights = (int) ChronoUnit.DAYS.between(checkIn, checkOut);
        if (nights <= 0) {
            throw new IllegalArgumentException("Дата виїзду має бути пізнішою за дату заїзду");
        }
        BigDecimal accommodation = pricePerNight.multiply(BigDecimal.valueOf(nights)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal taxRate = properties.pricing().touristTaxPerGuestNight() == null
                ? BigDecimal.ZERO : properties.pricing().touristTaxPerGuestNight();
        BigDecimal tax = taxRate.multiply(BigDecimal.valueOf((long) nights * guests)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = accommodation.add(tax);
        return new Quote(checkIn, checkOut, nights, guests, pricePerNight.setScale(2, RoundingMode.HALF_UP),
                accommodation, tax, total, properties.hotel().currency());
    }

    /** Застосовує розрахунок до бронювання. */
    public void apply(Booking booking, Quote quote) {
        booking.setCheckIn(quote.checkIn());
        booking.setCheckOut(quote.checkOut());
        booking.setNights(quote.nights());
        booking.setGuestsCount(quote.guests());
        booking.setPricePerNight(quote.pricePerNight());
        booking.setAccommodationAmount(quote.accommodationAmount());
        booking.setTaxAmount(quote.taxAmount());
        booking.setTotalAmount(quote.totalAmount());
        booking.recalculatePaymentStatus();
    }
}

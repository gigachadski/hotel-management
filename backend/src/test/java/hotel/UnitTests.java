package hotel;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import hotel.booking.Booking;
import hotel.booking.BookingStatus;
import hotel.booking.PaymentStatus;
import hotel.booking.PricingService;
import hotel.common.Formats;
import hotel.common.ValidationRules;
import hotel.config.AppProperties;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Модульні тести бізнес-правил, що не потребують бази даних.
 */
class UnitTests {

    static AppProperties properties() {
        return new AppProperties("http://localhost",
                new AppProperties.Hotel("Готель", "", "", "", "", "Europe/Kyiv", "14:00", "12:00", "UAH"),
                null,
                new AppProperties.Booking(Duration.ofMinutes(60), 3, 50, 30, 365),
                new AppProperties.Pricing(new BigDecimal("40.00")),
                null, null, null, null, null, null, null);
    }

    @Nested
    class Pricing {
        private final PricingService pricing = new PricingService(properties());

        @Test
        void calculatesNightsAccommodationAndTouristTax() {
            PricingService.Quote q = pricing.quote(new BigDecimal("1600.00"),
                    LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 15), 2);
            assertThat(q.nights()).isEqualTo(3);
            assertThat(q.accommodationAmount()).isEqualByComparingTo("4800.00");
            assertThat(q.taxAmount()).isEqualByComparingTo("240.00"); // 40 × 3 ночі × 2 гостя
            assertThat(q.totalAmount()).isEqualByComparingTo("5040.00");
        }

        @Test
        void rejectsCheckOutBeforeCheckIn() {
            assertThatThrownBy(() -> pricing.quote(new BigDecimal("1000"),
                    LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 12), 1))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class PaymentStatusCalculation {
        private Booking booking(String total, String paid, String refunded, BookingStatus status) {
            Booking b = new Booking();
            b.setTotalAmount(new BigDecimal(total));
            b.setPaidAmount(new BigDecimal(paid));
            b.setRefundedAmount(new BigDecimal(refunded));
            b.setStatus(status);
            b.recalculatePaymentStatus();
            return b;
        }

        @Test
        void unpaidPartialAndFull() {
            assertThat(booking("1000", "0", "0", BookingStatus.PENDING).getPaymentStatus()).isEqualTo(PaymentStatus.UNPAID);
            Booking partial = booking("1000", "400", "0", BookingStatus.CONFIRMED);
            assertThat(partial.getPaymentStatus()).isEqualTo(PaymentStatus.PARTIALLY_PAID);
            assertThat(partial.getBalanceDue()).isEqualByComparingTo("600");
            assertThat(booking("1000", "1000", "0", BookingStatus.CONFIRMED).getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        }

        @Test
        void refundsAndCancelledBalance() {
            Booking cancelled = booking("1000", "1000", "500", BookingStatus.CANCELLED);
            assertThat(cancelled.getPaymentStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
            assertThat(cancelled.getBalanceDue()).isEqualByComparingTo("0");
            assertThat(cancelled.getRefundable()).isEqualByComparingTo("500");
            assertThat(booking("1000", "1000", "1000", BookingStatus.CANCELLED).getPaymentStatus())
                    .isEqualTo(PaymentStatus.REFUNDED);
        }
    }

    @Nested
    class Validation {
        private final Pattern password = Pattern.compile(ValidationRules.PASSWORD);
        private final Pattern email = Pattern.compile(ValidationRules.EMAIL);
        private final Pattern phone = Pattern.compile(ValidationRules.PHONE);

        @Test
        void passwordRules() {
            assertThat(password.matcher("Hotel#2026").matches()).isTrue();
            assertThat(password.matcher("Готель#2026").matches()).isTrue(); // кирилиця — теж літери
            assertThat(password.matcher("Ab1!").matches()).isFalse();             // менше 8 символів
            assertThat(password.matcher("Abcdefgh1!Abcdefgh1!Abcde").matches()).isFalse(); // більше 24
            assertThat(password.matcher("Abcdefgh!").matches()).isFalse();        // без цифри
            assertThat(password.matcher("12345678!").matches()).isFalse();        // без літери
            assertThat(password.matcher("Abcdefgh1").matches()).isFalse();        // без спецсимволу
            assertThat(password.matcher("Abc def1!").matches()).isFalse();        // пробіл
        }

        @Test
        void emailAndPhoneRules() {
            assertThat(email.matcher("olena.petrenko@example.com").matches()).isTrue();
            assertThat(email.matcher("olena@example").matches()).isFalse();
            assertThat(email.matcher("olena example.com").matches()).isFalse();
            assertThat(phone.matcher(ValidationRules.normalizePhone("+380 (50) 123-45-67")).matches()).isTrue();
            assertThat(phone.matcher("12345").matches()).isFalse();
        }
    }

    @Nested
    class Formatting {
        @Test
        void ukrainianPluralsAndMoney() {
            assertThat(List.of(Formats.nights(1), Formats.nights(2), Formats.nights(5), Formats.nights(11), Formats.nights(21)))
                    .containsExactly("1 ніч", "2 ночі", "5 ночей", "11 ночей", "21 ніч");
            assertThat(Formats.money(new BigDecimal("12345.5"))).isEqualTo("12 345,50 грн");
        }
    }
}

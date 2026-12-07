package hotel.payment;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.booking.Booking;
import hotel.booking.BookingDtos.BookingDto;
import hotel.booking.BookingMapper;
import hotel.booking.BookingRepository;
import hotel.common.PageResponse;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Фінансовий контроль: перегляд транзакцій, зведення за період, запити на повернення коштів.
 */
@Service
public class FinanceService {

    private final PaymentRepository payments;
    private final BookingRepository bookings;
    private final BookingMapper mapper;
    private final Clock clock;

    public FinanceService(PaymentRepository payments, BookingRepository bookings, BookingMapper mapper, Clock clock) {
        this.payments = payments;
        this.bookings = bookings;
        this.mapper = mapper;
        this.clock = clock;
    }

    public record TransactionDto(UUID id, Payment.Type type, Payment.Method method, Payment.Status status,
                                 BigDecimal amount, String currency, String transactionId, String cardLast4,
                                 String description, String failureReason, Instant createdAt, Instant completedAt,
                                 Long bookingId, String bookingCode, String guestName, String roomNumber) {
        static TransactionDto from(Payment p) {
            Booking b = p.getBooking();
            return new TransactionDto(p.getPublicId(), p.getType(), p.getMethod(), p.getStatus(), p.getAmount(),
                    p.getCurrency(), p.getProviderTransactionId(), p.getCardLast4(), p.getDescription(),
                    p.getFailureReason(), p.getCreatedAt(), p.getCompletedAt(), b.getId(), b.getCode(),
                    b.getGuestFullName(), b.getRoom().getNumber());
        }
    }

    public record SummaryDto(LocalDate from, LocalDate to, BigDecimal payments, BigDecimal refunds, BigDecimal net,
                             long paymentsCount, long refundsCount, Map<Payment.Method, BigDecimal> byMethod,
                             long refundRequests) {
    }

    @Transactional(readOnly = true)
    public PageResponse<TransactionDto> transactions(LocalDate from, LocalDate to, Payment.Type type,
                                                     Payment.Status status, Payment.Method method, int page, int size) {
        Range range = range(from, to);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(payments.search(type, status, method, range.start(), range.end(), pageable),
                TransactionDto::from);
    }

    @Transactional(readOnly = true)
    public SummaryDto summary(LocalDate from, LocalDate to) {
        Range range = range(from, to);
        BigDecimal paid = payments.sumSucceeded(Payment.Type.PAYMENT, range.start(), range.end());
        BigDecimal refunded = payments.sumSucceeded(Payment.Type.REFUND, range.start(), range.end());
        Map<Payment.Method, BigDecimal> byMethod = new EnumMap<>(Payment.Method.class);
        for (Payment.Method m : Payment.Method.values()) {
            byMethod.put(m, BigDecimal.ZERO);
        }
        for (Object[] row : payments.sumPaymentsByMethod(range.start(), range.end())) {
            byMethod.put((Payment.Method) row[0], (BigDecimal) row[1]);
        }
        return new SummaryDto(range.from(), range.to(), paid, refunded, paid.subtract(refunded),
                payments.countSucceeded(Payment.Type.PAYMENT, range.start(), range.end()),
                payments.countSucceeded(Payment.Type.REFUND, range.start(), range.end()),
                byMethod, bookings.countByRefundRequestedTrue());
    }

    @Transactional(readOnly = true)
    public List<BookingDto> refundRequests() {
        return bookings.findRefundRequested().stream().map(mapper::toDto).toList();
    }

    /** Період у часовому поясі готелю; за замовчуванням — поточний місяць. */
    private Range range(LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = from == null ? today.withDayOfMonth(1) : from;
        LocalDate end = to == null ? today : to;
        if (end.isBefore(start)) {
            end = start;
        }
        ZoneId zone = clock.getZone();
        return new Range(start, end, start.atStartOfDay(zone).toInstant(), end.plusDays(1).atStartOfDay(zone).toInstant());
    }

    private record Range(LocalDate from, LocalDate to, Instant start, Instant end) {
    }
}

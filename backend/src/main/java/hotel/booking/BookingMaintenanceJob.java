package hotel.booking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import hotel.payment.PaymentService;

/**
 * Фонове завдання: звільнення номерів, утримуваних неоплаченими онлайн-бронюваннями.
 * Перед скасуванням виконується звірка зі шлюзом, щоб не скасувати бронювання, оплату якого вже проведено.
 */
@Component
public class BookingMaintenanceJob {

    private static final Logger log = LoggerFactory.getLogger(BookingMaintenanceJob.class);

    private final BookingService bookingService;
    private final PaymentService paymentService;

    public BookingMaintenanceJob(BookingService bookingService, PaymentService paymentService) {
        this.bookingService = bookingService;
        this.paymentService = paymentService;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void expireUnpaidHolds() {
        for (Long bookingId : bookingService.findExpiredHoldIds()) {
            try {
                paymentService.reconcilePendingForBooking(bookingId);
                if (bookingService.expireIfUnpaid(bookingId)) {
                    log.info("Неоплачене бронювання id={} автоматично скасовано", bookingId);
                }
            } catch (Exception e) {
                log.error("Помилка обробки простроченого бронювання id={}: {}", bookingId, e.getMessage(), e);
            }
        }
    }
}

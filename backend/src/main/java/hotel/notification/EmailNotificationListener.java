package hotel.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import hotel.booking.Booking;
import hotel.booking.BookingRepository;
import hotel.common.Formats;
import hotel.config.AppProperties;
import hotel.notification.NotificationService.AccountNotification;
import hotel.notification.NotificationService.BookingNotification;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Асинхронне формування HTML-листів за шаблонами Thymeleaf та їх відправлення.
 */
@Component
public class EmailNotificationListener {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationListener.class);
    private static final Locale UK = Locale.forLanguageTag("uk-UA");

    private final BookingRepository bookings;
    private final TemplateEngine templateEngine;
    private final MailService mailService;
    private final AppProperties properties;
    private final TransactionTemplate readOnlyTx;

    public EmailNotificationListener(BookingRepository bookings, TemplateEngine templateEngine, MailService mailService,
                                     AppProperties properties, PlatformTransactionManager txManager) {
        this.bookings = bookings;
        this.templateEngine = templateEngine;
        this.mailService = mailService;
        this.properties = properties;
        this.readOnlyTx = new TransactionTemplate(txManager);
        this.readOnlyTx.setReadOnly(true);
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onBookingNotification(BookingNotification event) {
        try {
            Mail mail = readOnlyTx.execute(status -> bookings.findById(event.bookingId())
                    .map(booking -> renderBookingMail(booking, event))
                    .orElse(null));
            if (mail != null) {
                mailService.send(mail.to(), mail.subject(), mail.html());
            }
        } catch (Exception e) {
            log.error("Помилка формування листа для бронювання id={}: {}", event.bookingId(), e.getMessage(), e);
        }
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onAccountNotification(AccountNotification event) {
        try {
            Context context = baseContext();
            context.setVariable("name", event.name());
            context.setVariable("link", event.link());
            context.setVariable("ttlMinutes", event.ttlMinutes());
            String html = templateEngine.process(event.template(), context);
            mailService.send(event.email(), event.subject() + " — " + properties.hotel().name(), html);
        } catch (Exception e) {
            log.error("Помилка надсилання листа «{}»: {}", event.subject(), e.getMessage(), e);
        }
    }

    private record Mail(String to, String subject, String html) {
    }

    private Mail renderBookingMail(Booking b, BookingNotification event) {
        Context context = baseContext();
        Map<String, Object> view = new HashMap<>();
        view.put("code", b.getCode());
        view.put("guestName", b.getGuestFullName());
        view.put("firstName", b.getGuestFirstName());
        view.put("roomName", b.getRoom().getName());
        view.put("roomNumber", b.getRoom().getNumber());
        view.put("category", b.getRoom().getCategory().getName());
        view.put("checkIn", Formats.date(b.getCheckIn()));
        view.put("checkOut", Formats.date(b.getCheckOut()));
        view.put("nights", Formats.nights(b.getNights()));
        view.put("guests", b.getGuestsCount());
        view.put("accommodation", Formats.money(b.getAccommodationAmount()));
        view.put("tax", Formats.money(b.getTaxAmount()));
        view.put("total", Formats.money(b.getTotalAmount()));
        view.put("paid", Formats.money(b.getNetPaid()));
        view.put("balance", Formats.money(b.getBalanceDue()));
        view.put("hasBalance", b.getBalanceDue().signum() > 0);
        view.put("amount", Formats.money(event.amount()));
        view.put("cancellationReason", b.getCancellationReason());
        view.put("link", properties.publicUrl() + "/account/bookings/" + b.getId());
        view.put("holdMinutes", properties.booking().unpaidHold().toMinutes());
        context.setVariable("b", view);

        String template;
        String subject;
        switch (event.type()) {
            case CREATED -> {
                template = "mail/booking-created";
                subject = "Бронювання " + b.getCode() + " створено";
            }
            case PAID -> {
                template = "mail/booking-voucher";
                subject = "Ваучер на проживання — бронювання " + b.getCode() + " оплачено";
            }
            case PAYMENT_RECEIVED -> {
                template = "mail/payment-received";
                subject = "Оплату за бронюванням " + b.getCode() + " отримано";
            }
            case CANCELLED -> {
                template = "mail/booking-cancelled";
                subject = "Бронювання " + b.getCode() + " скасовано";
            }
            case REFUNDED -> {
                template = "mail/refund";
                subject = "Повернення коштів за бронюванням " + b.getCode();
            }
            case UPDATED -> {
                template = "mail/booking-updated";
                subject = "Бронювання " + b.getCode() + " змінено";
            }
            default -> throw new IllegalStateException("Невідомий тип сповіщення");
        }
        String html = templateEngine.process(template, context);
        return new Mail(b.getGuestEmail(), subject + " — " + properties.hotel().name(), html);
    }

    private Context baseContext() {
        Context context = new Context(UK);
        context.setVariable("hotel", properties.hotel());
        context.setVariable("publicUrl", properties.publicUrl());
        return context;
    }
}

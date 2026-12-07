package hotel.notification;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import hotel.user.User;

import java.math.BigDecimal;

/**
 * Точка входу для надсилання сповіщень. Методи лише публікують події, а самі листи
 * формуються і надсилаються асинхронно ПІСЛЯ успішного завершення транзакції
 * (див. {@link EmailNotificationListener}) — отже, гість не отримає лист про операцію, що була відкочена.
 */
@Service
public class NotificationService {

    private final ApplicationEventPublisher publisher;

    public NotificationService(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    /** Тип події бронювання, про яку потрібно повідомити гостя. */
    public enum BookingNotificationType {
        CREATED, PAID, PAYMENT_RECEIVED, CANCELLED, REFUNDED, UPDATED
    }

    public record BookingNotification(Long bookingId, BookingNotificationType type, BigDecimal amount) {
    }

    public record AccountNotification(String email, String name, String template, String subject, String link,
                                      long ttlMinutes) {
    }

    public void bookingCreated(Long bookingId) {
        publisher.publishEvent(new BookingNotification(bookingId, BookingNotificationType.CREATED, null));
    }

    /** Повна оплата — надсилається ваучер на поселення. */
    public void bookingPaid(Long bookingId, BigDecimal amount) {
        publisher.publishEvent(new BookingNotification(bookingId, BookingNotificationType.PAID, amount));
    }

    /** Часткова оплата (наприклад, на рецепції). */
    public void paymentReceived(Long bookingId, BigDecimal amount) {
        publisher.publishEvent(new BookingNotification(bookingId, BookingNotificationType.PAYMENT_RECEIVED, amount));
    }

    public void bookingCancelled(Long bookingId) {
        publisher.publishEvent(new BookingNotification(bookingId, BookingNotificationType.CANCELLED, null));
    }

    public void bookingUpdated(Long bookingId) {
        publisher.publishEvent(new BookingNotification(bookingId, BookingNotificationType.UPDATED, null));
    }

    public void refundProcessed(Long bookingId, BigDecimal amount) {
        publisher.publishEvent(new BookingNotification(bookingId, BookingNotificationType.REFUNDED, amount));
    }

    public void sendPasswordReset(User user, String link, long ttlMinutes) {
        publisher.publishEvent(new AccountNotification(user.getEmail(), user.getFirstName(), "mail/password-reset",
                "Відновлення пароля", link, ttlMinutes));
    }

    public void sendPasswordChanged(User user) {
        publisher.publishEvent(new AccountNotification(user.getEmail(), user.getFirstName(), "mail/password-changed",
                "Пароль облікового запису змінено", null, 0));
    }
}

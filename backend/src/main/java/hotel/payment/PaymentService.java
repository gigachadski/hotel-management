package hotel.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.auth.AuthenticatedUser;
import hotel.booking.Booking;
import hotel.booking.BookingDtos.BookingDto;
import hotel.booking.BookingDtos.PayResponse;
import hotel.booking.BookingDtos.PaymentStatusDto;
import hotel.booking.BookingDtos.RecordPaymentRequest;
import hotel.booking.BookingDtos.RefundMethod;
import hotel.booking.BookingDtos.RefundRequest;
import hotel.booking.BookingEventLogger;
import hotel.booking.BookingMapper;
import hotel.booking.BookingRepository;
import hotel.booking.BookingStatus;
import hotel.common.ApiException;
import hotel.common.Formats;
import hotel.config.AppProperties;
import hotel.notification.NotificationService;
import hotel.payment.gateway.GatewayCallback;
import hotel.payment.gateway.PaymentGateway;
import hotel.payment.gateway.PaymentGateway.GatewayResult;
import hotel.payment.gateway.PaymentGateway.GatewayStatus;
import hotel.user.UserRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Виконання фінансових транзакцій (ТЗ 4.1.2.6, UC-04):
 * онлайн-оплата через платіжний шлюз, оплата на рецепції, повернення коштів.
 * Усі зміни балансу бронювання виконуються в транзакціях БД із блокуванням рядка бронювання.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final BookingRepository bookings;
    private final UserRepository users;
    private final PaymentGateway gateway;
    private final BookingEventLogger events;
    private final BookingMapper mapper;
    private final NotificationService notifications;
    private final AppProperties properties;
    private final Clock clock;

    public PaymentService(PaymentRepository payments, BookingRepository bookings, UserRepository users,
                          PaymentGateway gateway, BookingEventLogger events, BookingMapper mapper,
                          NotificationService notifications, AppProperties properties, Clock clock) {
        this.payments = payments;
        this.bookings = bookings;
        this.users = users;
        this.gateway = gateway;
        this.events = events;
        this.mapper = mapper;
        this.notifications = notifications;
        this.properties = properties;
        this.clock = clock;
    }

    // =====================================================================
    //  Онлайн-оплата
    // =====================================================================

    /**
     * Створює платіжну сесію у шлюзі та повертає адресу захищеної сторінки оплати (ТЗ 4.1.2.6.1).
     */
    @Transactional
    public PayResponse startOnlinePayment(AuthenticatedUser me, Long bookingId) {
        Booking booking = lockBooking(bookingId);
        if (booking.getGuest() == null || !booking.getGuest().getId().equals(me.id())) {
            throw ApiException.notFound("Бронювання не знайдено");
        }
        if (!mapper.canPay(booking)) {
            if (booking.getBalanceDue().signum() <= 0) {
                throw ApiException.rule("ALREADY_PAID", "Бронювання вже оплачено");
            }
            throw ApiException.rule("CANNOT_PAY", booking.getStatus() == BookingStatus.PENDING
                    ? "Час на оплату бронювання минув. Створіть нове бронювання."
                    : "Оплата цього бронювання неможлива");
        }
        // попередні незавершені спроби оплати анулюються (і в нашій БД, і в платіжній системі)
        payments.findPendingOnline(booking.getId()).forEach(p -> {
            p.setStatus(Payment.Status.CANCELLED);
            p.setFailureReason("Замінено новою спробою оплати");
            if (p.getProviderSessionId() != null && gateway.name().equals(p.getProvider())) {
                gateway.expireCheckout(p.getProviderSessionId());
            }
        });
        Instant now = clock.instant();
        BigDecimal amount = booking.getBalanceDue();
        Payment payment = new Payment(booking, Payment.Type.PAYMENT, Payment.Method.ONLINE, Payment.Status.PENDING,
                amount, properties.hotel().currency(), "Онлайн-оплата бронювання " + booking.getCode(),
                users.getReferenceById(me.id()), now);
        payment.setProvider(gateway.name());
        payments.save(payment);

        PaymentGateway.CheckoutSession session = gateway.createCheckout(new PaymentGateway.CheckoutRequest(
                payment.getPublicId().toString(), amount, payment.getCurrency(),
                "Бронювання " + booking.getCode() + ": " + booking.getRoom().getName() + ", "
                        + Formats.date(booking.getCheckIn()) + " – " + Formats.date(booking.getCheckOut()),
                properties.hotel().name(),
                booking.getGuestEmail(),
                properties.publicUrl() + "/payment/result",
                properties.publicUrl() + "/account/bookings/" + booking.getId(),
                properties.payment().callbackUrl()));
        payment.setProviderSessionId(session.sessionId());

        // продовжуємо утримання номера на час проходження оплати
        if (booking.getStatus() == BookingStatus.PENDING && booking.getHoldExpiresAt() != null) {
            Instant extended = now.plus(properties.payment().sessionTtl());
            if (booking.getHoldExpiresAt().isBefore(extended)) {
                booking.setHoldExpiresAt(extended);
            }
        }
        events.log(booking, "PAYMENT_STARTED", "Гість перейшов до онлайн-оплати на суму " + Formats.money(amount), me);
        return new PayResponse(payment.getPublicId(), session.redirectUrl());
    }

    /**
     * Обробка серверного сповіщення від платіжного шлюзу (webhook). Підпис перевіряється в контролері.
     * Операція ідемпотентна: повторні сповіщення не змінюють стан.
     */
    @Transactional
    public void handleCallback(GatewayCallback callback) {
        UUID paymentId;
        try {
            paymentId = UUID.fromString(callback.merchantReference());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw ApiException.badRequest("UNKNOWN_PAYMENT", "Невідомий платіж");
        }
        GatewayStatus status;
        try {
            status = GatewayStatus.valueOf(callback.status());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw ApiException.badRequest("INVALID_STATUS", "Некоректний статус платежу");
        }
        applyGatewayResult(paymentId, new GatewayResult(callback.sessionId(), callback.merchantReference(), status,
                callback.transactionId(), callback.amount(), callback.currency(), callback.cardLast4(),
                callback.failureReason()));
    }

    /**
     * Статус платежу для сторінки результату оплати. Якщо webhook ще не надійшов — виконується звірка зі шлюзом.
     */
    @Transactional
    public PaymentStatusDto getStatus(AuthenticatedUser me, UUID paymentId) {
        Payment payment = payments.findByPublicId(paymentId)
                .orElseThrow(() -> ApiException.notFound("Платіж не знайдено"));
        Booking booking = payment.getBooking();
        boolean owner = booking.getGuest() != null && booking.getGuest().getId().equals(me.id());
        if (!owner && !me.isAdmin()) {
            throw ApiException.notFound("Платіж не знайдено");
        }
        if (payment.getStatus() == Payment.Status.PENDING && payment.getProviderSessionId() != null) {
            reconcile(payment.getId());
        }
        Payment fresh = payments.findByPublicId(paymentId).orElseThrow();
        Booking b = fresh.getBooking();
        return new PaymentStatusDto(fresh.getPublicId(), fresh.getStatus(), fresh.getFailureReason(), fresh.getAmount(),
                b.getId(), b.getCode(), b.getStatus(), b.getPaymentStatus());
    }

    /**
     * Подія платіжної системи про зміну стану сесії (webhook Stripe, підпис уже перевірено).
     * Дані події не застосовуються напряму: стан звіряється запитом до API платіжної системи.
     */
    @Transactional
    public void handleSessionEvent(String sessionId) {
        Payment payment = payments.findByProviderSessionId(sessionId).orElse(null);
        if (payment == null) {
            log.warn("Подія платіжної системи для невідомої сесії {}", sessionId);
            return;
        }
        // анульовану спробу теж звіряємо: гість міг оплатити стару сторінку оплати
        if (payment.getStatus() == Payment.Status.PENDING || payment.getStatus() == Payment.Status.CANCELLED) {
            reconcile(payment.getId());
        }
    }

    /** Звірка незавершених онлайн-оплат бронювання зі шлюзом (використовується планувальником). */
    @Transactional
    public void reconcilePendingForBooking(Long bookingId) {
        payments.findPendingOnline(bookingId).forEach(p -> reconcile(p.getId()));
    }

    private void reconcile(Long paymentId) {
        Payment payment = payments.findById(paymentId).orElseThrow();
        if (payment.getProviderSessionId() == null) {
            return;
        }
        GatewayResult result = gateway.fetchStatus(payment.getProviderSessionId());
        if (result.status() != GatewayStatus.PENDING) {
            applyGatewayResult(payment.getPublicId(), result);
        }
    }

    /**
     * Застосування результату транзакції: при успіху бронювання автоматично отримує статус «Оплачено»,
     * підтверджується, а гостю надсилається ваучер (ТЗ 4.1.2.6.2–4.1.2.6.3).
     */
    private void applyGatewayResult(UUID paymentId, GatewayResult result) {
        Payment found = payments.findByPublicId(paymentId)
                .orElseThrow(() -> ApiException.notFound("Платіж не знайдено"));
        // спочатку блокуємо бронювання, потім платіж — єдиний порядок блокувань в усіх операціях
        Booking booking = lockBooking(found.getBooking().getId());
        Payment payment = payments.findByPublicIdForUpdate(paymentId).orElseThrow();
        if (payment.getStatus() == Payment.Status.SUCCEEDED || payment.getStatus() == Payment.Status.FAILED) {
            return; // ідемпотентність
        }
        if (result.sessionId() != null && payment.getProviderSessionId() != null
                && !payment.getProviderSessionId().equals(result.sessionId())) {
            log.warn("Невідповідність сесії шлюзу для платежу {}", paymentId);
            return;
        }
        Instant now = clock.instant();
        if (result.status() == GatewayStatus.FAILED) {
            boolean wasCancelled = payment.getStatus() == Payment.Status.CANCELLED;
            payment.setStatus(Payment.Status.FAILED);
            payment.setFailureReason(result.failureReason());
            payment.setCardLast4(result.cardLast4());
            payment.setCompletedAt(now);
            if (!wasCancelled) {
                events.log(booking, "PAYMENT_FAILED", "Онлайн-оплата не пройшла: " + result.failureReason(), null);
            }
            return;
        }
        if (result.amount() == null || payment.getAmount().compareTo(result.amount()) != 0
                || !payment.getCurrency().equals(result.currency())) {
            log.error("Сума/валюта платежу {} не збігається з даними шлюзу", paymentId);
            throw ApiException.badRequest("AMOUNT_MISMATCH", "Сума платежу не збігається");
        }
        payment.setStatus(Payment.Status.SUCCEEDED);
        payment.setProviderTransactionId(result.transactionId());
        payment.setCardLast4(result.cardLast4());
        payment.setFailureReason(null);
        payment.setCompletedAt(now);
        booking.setPaidAmount(booking.getPaidAmount().add(payment.getAmount()));
        booking.recalculatePaymentStatus();
        if (booking.getStatus() != BookingStatus.CANCELLED && booking.getRefundable().signum() > 0) {
            booking.setRefundRequested(true); // переплата (наприклад, дві паралельні оплати)
        }
        events.log(booking, "PAYMENT_SUCCEEDED", "Отримано онлайн-оплату " + Formats.money(payment.getAmount())
                + " (картка •••• " + result.cardLast4() + ", транзакція " + result.transactionId() + ")", null);

        if (booking.getStatus() == BookingStatus.PENDING) {
            booking.setStatus(BookingStatus.CONFIRMED);
            booking.setHoldExpiresAt(null);
            events.log(booking, "CONFIRMED", "Бронювання автоматично підтверджено після оплати", null);
        } else if (booking.getStatus() == BookingStatus.CANCELLED) {
            handlePaymentForCancelledBooking(booking, payment);
            return;
        }
        if (booking.getBalanceDue().signum() == 0) {
            notifications.bookingPaid(booking.getId(), payment.getAmount());
        } else {
            notifications.paymentReceived(booking.getId(), payment.getAmount());
        }
        log.info("Бронювання {} оплачено онлайн ({})", booking.getCode(), payment.getAmount());
    }

    /**
     * Оплата надійшла для бронювання, яке вже було автоматично скасоване (закінчився час утримання).
     * Якщо номер досі вільний — бронювання відновлюється, інакше кошти автоматично повертаються.
     */
    private void handlePaymentForCancelledBooking(Booking booking, Payment payment) {
        boolean free = !bookings.existsOverlap(booking.getRoom().getId(), booking.getCheckIn(), booking.getCheckOut(),
                booking.getId(), BookingStatus.ACTIVE);
        boolean notStarted = !booking.getCheckIn().isBefore(java.time.LocalDate.now(clock));
        if (free && notStarted) {
            booking.setStatus(BookingStatus.CONFIRMED);
            booking.setCancelledAt(null);
            booking.setCancellationReason(null);
            booking.setRefundRequested(false);
            bookings.flush();
            events.log(booking, "RESTORED", "Бронювання відновлено після отримання оплати", null);
            notifications.bookingPaid(booking.getId(), payment.getAmount());
            return;
        }
        PaymentGateway.RefundResult refund = gateway.refund(payment.getProviderTransactionId(), payment.getAmount(),
                "Номер вже недоступний");
        recordRefund(booking, payment, payment.getAmount(), refund, Payment.Method.ONLINE, null,
                "Автоматичне повернення: номер на ці дати вже недоступний");
    }

    // =====================================================================
    //  Операції адміністратора
    // =====================================================================

    /** Фіксація оплати на рецепції (готівка або POS-термінал). */
    @Transactional
    public BookingDto recordDeskPayment(AuthenticatedUser me, Long bookingId, RecordPaymentRequest request) {
        if (request.method() == Payment.Method.ONLINE) {
            throw ApiException.badRequest("INVALID_METHOD", "Онлайн-оплату здійснює гість через платіжний шлюз");
        }
        Booking booking = lockBooking(bookingId);
        if (!booking.getStatus().isActive()) {
            throw ApiException.rule("BOOKING_NOT_ACTIVE", "Оплату можна прийняти лише за активним бронюванням");
        }
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(booking.getBalanceDue()) > 0) {
            throw ApiException.rule("OVERPAYMENT", "Сума перевищує залишок до сплати ("
                    + Formats.money(booking.getBalanceDue()) + ")");
        }
        Payment payment = new Payment(booking, Payment.Type.PAYMENT, request.method(), Payment.Status.SUCCEEDED,
                amount, properties.hotel().currency(),
                request.note() == null || request.note().isBlank() ? "Оплата на рецепції" : request.note().trim(),
                users.getReferenceById(me.id()), clock.instant());
        payments.save(payment);
        booking.setPaidAmount(booking.getPaidAmount().add(amount));
        booking.recalculatePaymentStatus();
        if (booking.getStatus() == BookingStatus.PENDING) {
            booking.setStatus(BookingStatus.CONFIRMED);
            booking.setHoldExpiresAt(null);
        }
        events.log(booking, "PAYMENT_SUCCEEDED", "Прийнято оплату " + Formats.money(amount) + " ("
                + (request.method() == Payment.Method.CASH ? "готівка" : "POS-термінал") + ")", me);
        if (booking.getBalanceDue().signum() == 0) {
            notifications.bookingPaid(booking.getId(), amount);
        } else {
            notifications.paymentReceived(booking.getId(), amount);
        }
        return mapper.toDto(booking);
    }

    /**
     * Повне або часткове повернення коштів (наприклад, після скасування бронювання клієнтом).
     * Для онлайн-оплат повернення ініціюється через платіжний шлюз на картку гостя.
     */
    @Transactional
    public BookingDto refund(AuthenticatedUser me, Long bookingId, RefundRequest request) {
        Booking booking = lockBooking(bookingId);
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal maxRefund = booking.getStatus() == BookingStatus.CANCELLED || booking.getStatus() == BookingStatus.CHECKED_OUT
                ? booking.getNetPaid() : booking.getRefundable();
        if (maxRefund.signum() <= 0) {
            throw ApiException.rule("NOTHING_TO_REFUND", "Немає коштів для повернення");
        }
        if (amount.compareTo(maxRefund) > 0) {
            throw ApiException.rule("REFUND_TOO_LARGE", "Сума повернення перевищує доступну ("
                    + Formats.money(maxRefund) + ")");
        }
        String reason = request.reason() == null || request.reason().isBlank()
                ? "Повернення коштів" : request.reason().trim();

        if (request.method() == RefundMethod.CASH) {
            recordRefund(booking, null, amount, new PaymentGateway.RefundResult(true, null, "OK"),
                    Payment.Method.CASH, me, reason);
            return mapper.toDto(booking);
        }

        // повернення на картку: розподіляємо суму між успішними онлайн-оплатами (від найновіших)
        List<Payment> all = payments.findByBooking(bookingId);
        List<Payment> onlinePayments = all.stream()
                .filter(p -> p.getType() == Payment.Type.PAYMENT && p.getMethod() == Payment.Method.ONLINE
                        && p.getStatus() == Payment.Status.SUCCEEDED)
                .sorted(Comparator.comparing(Payment::getCreatedAt).reversed())
                .toList();
        List<BigDecimal> availableByPayment = onlinePayments.stream()
                .map(original -> original.getAmount().subtract(all.stream()
                        .filter(p -> p.getType() == Payment.Type.REFUND && p.getStatus() == Payment.Status.SUCCEEDED
                                && p.getParentPayment() != null
                                && p.getParentPayment().getId().equals(original.getId()))
                        .map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add)))
                .toList();
        BigDecimal onlineAvailable = availableByPayment.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (amount.compareTo(onlineAvailable) > 0) {
            throw ApiException.rule("REFUND_EXCEEDS_ONLINE", onlineAvailable.signum() == 0
                    ? "За бронюванням немає онлайн-оплат. Оберіть повернення готівкою."
                    : "На картку можна повернути не більше " + Formats.money(onlineAvailable)
                    + ". Решту поверніть готівкою.");
        }
        // зовнішні виклики шлюзу незворотні, тому помилка не відкочує вже виконані повернення,
        // а фіксується в історії платежів
        BigDecimal remaining = amount;
        for (int i = 0; i < onlinePayments.size() && remaining.signum() > 0; i++) {
            BigDecimal available = availableByPayment.get(i);
            if (available.signum() <= 0) {
                continue;
            }
            Payment original = onlinePayments.get(i);
            BigDecimal part = remaining.min(available);
            PaymentGateway.RefundResult result = gateway.refund(original.getProviderTransactionId(), part, reason);
            recordRefund(booking, original, part, result, Payment.Method.ONLINE, me, reason);
            if (!result.success()) {
                break;
            }
            remaining = remaining.subtract(part);
        }
        return mapper.toDto(booking);
    }

    /** Закрити запит на повернення без повернення коштів (наприклад, за умовами тарифу). */
    @Transactional
    public BookingDto dismissRefundRequest(AuthenticatedUser me, Long bookingId, String note) {
        Booking booking = lockBooking(bookingId);
        booking.setRefundRequested(false);
        events.log(booking, "REFUND_DISMISSED", "Запит на повернення закрито без повернення коштів"
                + (note == null || note.isBlank() ? "" : ": " + note.trim()), me);
        return mapper.toDto(booking);
    }

    private void recordRefund(Booking booking, Payment original, BigDecimal amount, PaymentGateway.RefundResult result,
                              Payment.Method method, AuthenticatedUser actor, String reason) {
        Payment refund = new Payment(booking, Payment.Type.REFUND, method,
                result.success() ? Payment.Status.SUCCEEDED : Payment.Status.FAILED, amount,
                properties.hotel().currency(), reason, actor == null ? null : users.getReferenceById(actor.id()),
                clock.instant());
        refund.setParentPayment(original);
        if (original != null) {
            refund.setProvider(original.getProvider());
            refund.setCardLast4(original.getCardLast4());
        }
        refund.setProviderTransactionId(result.refundId());
        if (!result.success()) {
            refund.setFailureReason(result.message());
            refund.setCompletedAt(clock.instant());
        }
        payments.save(refund);
        if (result.success()) {
            booking.setRefundedAmount(booking.getRefundedAmount().add(amount));
            booking.recalculatePaymentStatus();
            booking.setRefundRequested(false);
            events.log(booking, "REFUNDED", "Повернено " + Formats.money(amount)
                    + (method == Payment.Method.CASH ? " готівкою" : " на картку") + ". " + reason, actor);
            notifications.refundProcessed(booking.getId(), amount);
        } else {
            events.log(booking, "REFUND_FAILED", "Повернення не виконано: " + result.message(), actor);
        }
    }

    private Booking lockBooking(Long id) {
        return bookings.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Бронювання не знайдено"));
    }
}

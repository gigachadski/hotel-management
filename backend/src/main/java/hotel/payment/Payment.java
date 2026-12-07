package hotel.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import hotel.booking.Booking;
import hotel.user.User;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Фінансова транзакція: оплата або повернення коштів за бронюванням.
 */
@Entity
@Table(name = "payments")
public class Payment {

    /** Тип транзакції. */
    public enum Type { PAYMENT, REFUND }

    /** Спосіб оплати. */
    public enum Method {
        /** Онлайн через платіжний шлюз. */
        ONLINE,
        /** Готівкою на рецепції. */
        CASH,
        /** Банківською карткою через POS-термінал на рецепції. */
        CARD_TERMINAL
    }

    /** Стан транзакції. */
    public enum Status { PENDING, SUCCEEDED, FAILED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false)
    private UUID publicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Method method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private String currency;

    private String provider;

    @Column(name = "provider_session_id")
    private String providerSessionId;

    @Column(name = "provider_transaction_id")
    private String providerTransactionId;

    @Column(name = "card_last4")
    private String cardLast4;

    private String description;

    @Column(name = "failure_reason")
    private String failureReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_payment_id")
    private Payment parentPayment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private User createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected Payment() {
    }

    public Payment(Booking booking, Type type, Method method, Status status, BigDecimal amount, String currency,
                   String description, User createdBy, Instant now) {
        this.publicId = UUID.randomUUID();
        this.booking = booking;
        this.type = type;
        this.method = method;
        this.status = status;
        this.amount = amount;
        this.currency = currency;
        this.description = description;
        this.createdBy = createdBy;
        this.createdAt = now;
        if (status == Status.SUCCEEDED) {
            this.completedAt = now;
        }
    }

    public boolean isFinal() {
        return status != Status.PENDING;
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public Booking getBooking() {
        return booking;
    }

    public Type getType() {
        return type;
    }

    public Method getMethod() {
        return method;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getProviderSessionId() {
        return providerSessionId;
    }

    public void setProviderSessionId(String providerSessionId) {
        this.providerSessionId = providerSessionId;
    }

    public String getProviderTransactionId() {
        return providerTransactionId;
    }

    public void setProviderTransactionId(String providerTransactionId) {
        this.providerTransactionId = providerTransactionId;
    }

    public String getCardLast4() {
        return cardLast4;
    }

    public void setCardLast4(String cardLast4) {
        this.cardLast4 = cardLast4;
    }

    public String getDescription() {
        return description;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public Payment getParentPayment() {
        return parentPayment;
    }

    public void setParentPayment(Payment parentPayment) {
        this.parentPayment = parentPayment;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}

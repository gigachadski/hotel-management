package hotel.booking;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import hotel.common.ValidationRules;
import hotel.payment.Payment;
import hotel.room.HousekeepingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * DTO модуля бронювання.
 */
public final class BookingDtos {

    private BookingDtos() {
    }

    /** Бронювання гостем (UC-03). Контактні дані беруться з профілю. */
    public record CreateBookingRequest(
            @NotNull(message = "Оберіть номер") Long roomId,
            @NotNull(message = "Вкажіть дату заїзду") LocalDate checkIn,
            @NotNull(message = "Вкажіть дату виїзду") LocalDate checkOut,
            @NotNull(message = "Вкажіть кількість гостей")
            @Min(value = 1, message = "Мінімум 1 гість") @Max(value = 20, message = "Забагато гостей") Integer guests,
            @Size(max = 1000, message = "Побажання задовгі") String notes) {
    }

    /** Контактні дані гостя (вводяться адміністратором). */
    public record GuestInfo(
            @NotBlank(message = "Вкажіть ім'я")
            @Size(max = 100)
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String firstName,
            @NotBlank(message = "Вкажіть прізвище")
            @Size(max = 100)
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String lastName,
            @NotBlank(message = "Вкажіть електронну пошту")
            @Size(max = 255)
            @Pattern(regexp = ValidationRules.EMAIL, message = ValidationRules.EMAIL_MESSAGE)
            String email,
            @NotBlank(message = "Вкажіть номер телефону")
            @Pattern(regexp = ValidationRules.PHONE, message = ValidationRules.PHONE_MESSAGE)
            String phone) {
    }

    /** Створення бронювання адміністратором (UC-06). */
    public record AdminCreateBookingRequest(
            @NotNull(message = "Оберіть номер") Long roomId,
            @NotNull(message = "Вкажіть дату заїзду") LocalDate checkIn,
            @NotNull(message = "Вкажіть дату виїзду") LocalDate checkOut,
            @NotNull(message = "Вкажіть кількість гостей")
            @Min(value = 1, message = "Мінімум 1 гість") @Max(value = 20) Integer guests,
            @NotNull @Valid GuestInfo guest,
            @Size(max = 1000) String notes,
            Boolean confirmed) {
    }

    /** Редагування бронювання адміністратором: перенесення дат, зміна номера, даних гостя. */
    public record AdminUpdateBookingRequest(
            @NotNull(message = "Оберіть номер") Long roomId,
            @NotNull(message = "Вкажіть дату заїзду") LocalDate checkIn,
            @NotNull(message = "Вкажіть дату виїзду") LocalDate checkOut,
            @NotNull(message = "Вкажіть кількість гостей")
            @Min(value = 1, message = "Мінімум 1 гість") @Max(value = 20) Integer guests,
            @NotNull @Valid GuestInfo guest,
            @Size(max = 1000) String notes) {
    }

    /** Дії зі статусом бронювання. */
    public enum StatusAction { CONFIRM, CHECK_IN, CHECK_OUT, CANCEL }

    public record StatusActionRequest(@NotNull(message = "Оберіть дію") StatusAction action,
                                      @Size(max = 500) String reason) {
    }

    public record CancelRequest(@Size(max = 500, message = "Причина задовга") String reason) {
    }

    /** Фіксація оплати на рецепції. */
    public record RecordPaymentRequest(
            @NotNull(message = "Вкажіть суму")
            @DecimalMin(value = "0.01", message = "Сума має бути більшою за 0")
            @DecimalMax(value = "10000000", message = "Сума завелика")
            @Digits(integer = 10, fraction = 2, message = "Не більше 2 знаків після коми")
            BigDecimal amount,
            @NotNull(message = "Оберіть спосіб оплати") Payment.Method method,
            @Size(max = 300) String note) {
    }

    /** Спосіб повернення коштів. */
    public enum RefundMethod {
        /** На картку, з якої здійснено онлайн-оплату (через платіжний шлюз). */
        ORIGINAL,
        /** Готівкою на рецепції. */
        CASH
    }

    public record RefundRequest(
            @NotNull(message = "Вкажіть суму")
            @DecimalMin(value = "0.01", message = "Сума має бути більшою за 0")
            @Digits(integer = 10, fraction = 2, message = "Не більше 2 знаків після коми")
            BigDecimal amount,
            @NotNull(message = "Оберіть спосіб повернення") RefundMethod method,
            @Size(max = 300) String reason) {
    }

    public record BookingDto(
            Long id, String code, BookingStatus status, PaymentStatus paymentStatus, BookingSource source,
            Long roomId, String roomNumber, String roomName, String categoryName, String roomPhotoUrl,
            Long guestId, String guestFirstName, String guestLastName, String guestEmail, String guestPhone,
            int guestsCount, LocalDate checkIn, LocalDate checkOut, int nights,
            BigDecimal pricePerNight, BigDecimal accommodationAmount, BigDecimal taxAmount, BigDecimal totalAmount,
            BigDecimal paidAmount, BigDecimal refundedAmount, BigDecimal netPaid, BigDecimal balanceDue,
            BigDecimal refundable, boolean refundRequested, BigDecimal suggestedRefund,
            String notes, String cancellationReason, Instant holdExpiresAt,
            Instant checkedInAt, Instant checkedOutAt, Instant cancelledAt, Instant createdAt,
            boolean canCancel, boolean canPay) {
    }

    public record PaymentDto(UUID id, Payment.Type type, Payment.Method method, Payment.Status status,
                             BigDecimal amount, String currency, String provider, String transactionId,
                             String cardLast4, String description, String failureReason,
                             Instant createdAt, Instant completedAt) {

        public static PaymentDto from(Payment p) {
            return new PaymentDto(p.getPublicId(), p.getType(), p.getMethod(), p.getStatus(), p.getAmount(),
                    p.getCurrency(), p.getProvider(), p.getProviderTransactionId(), p.getCardLast4(),
                    p.getDescription(), p.getFailureReason(), p.getCreatedAt(), p.getCompletedAt());
        }
    }

    public record BookingEventDto(String type, String message, String actorName, Instant createdAt) {
        public static BookingEventDto from(BookingEvent e) {
            return new BookingEventDto(e.getType(), e.getMessage(), e.getActorName(), e.getCreatedAt());
        }
    }

    public record BookingDetailsDto(BookingDto booking, List<PaymentDto> payments, List<BookingEventDto> events) {
    }

    // ---------- «Шахматка» ----------

    public record ChessRoom(Long id, String number, String name, String categoryName, int floor, int capacity,
                            HousekeepingStatus housekeepingStatus, boolean occupied, boolean active) {
    }

    public record ChessBooking(Long id, String code, Long roomId, LocalDate checkIn, LocalDate checkOut,
                               BookingStatus status, PaymentStatus paymentStatus, String guestName, int guestsCount,
                               BigDecimal totalAmount, BigDecimal balanceDue) {
    }

    public record ChessboardDto(LocalDate from, LocalDate to, LocalDate today, List<ChessRoom> rooms,
                                List<ChessBooking> bookings) {
    }

    // ---------- Оплата ----------

    public record PayResponse(UUID paymentId, String redirectUrl) {
    }

    public record PaymentStatusDto(UUID paymentId, Payment.Status status, String failureReason, BigDecimal amount,
                                   Long bookingId, String bookingCode, BookingStatus bookingStatus,
                                   PaymentStatus bookingPaymentStatus) {
    }
}

package hotel.booking;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import hotel.auth.AuthenticatedUser;
import hotel.booking.BookingDtos.AdminCreateBookingRequest;
import hotel.booking.BookingDtos.AdminUpdateBookingRequest;
import hotel.booking.BookingDtos.BookingDetailsDto;
import hotel.booking.BookingDtos.BookingDto;
import hotel.booking.BookingDtos.CancelRequest;
import hotel.booking.BookingDtos.ChessboardDto;
import hotel.booking.BookingDtos.RecordPaymentRequest;
import hotel.booking.BookingDtos.RefundRequest;
import hotel.booking.BookingDtos.StatusActionRequest;
import hotel.common.PageResponse;
import hotel.payment.PaymentService;

import java.time.LocalDate;

/**
 * Управління бронюваннями адміністратором (UC-06, UC-08, FR-09, FR-11, FR-12).
 */
@RestController
@RequestMapping("/api/admin")
public class AdminBookingController {

    private final BookingService bookingService;
    private final PaymentService paymentService;

    public AdminBookingController(BookingService bookingService, PaymentService paymentService) {
        this.bookingService = bookingService;
        this.paymentService = paymentService;
    }

    @GetMapping("/chessboard")
    public ChessboardDto chessboard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(defaultValue = "21") int days) {
        return bookingService.chessboard(from, days);
    }

    @GetMapping("/bookings")
    public PageResponse<BookingDto> search(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) Boolean refundRequested,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return bookingService.search(search, status, from, to, roomId, refundRequested, page, size);
    }

    @GetMapping("/bookings/{id}")
    public BookingDetailsDto get(@PathVariable Long id) {
        return bookingService.getDetails(id);
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingDto create(@AuthenticationPrincipal AuthenticatedUser me,
                             @Valid @RequestBody AdminCreateBookingRequest request) {
        return bookingService.createByAdmin(me, request);
    }

    @PutMapping("/bookings/{id}")
    public BookingDto update(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                             @Valid @RequestBody AdminUpdateBookingRequest request) {
        return bookingService.update(me, id, request);
    }

    /** Зміна статусу: підтвердження, поселення (check-in), виселення (check-out), скасування. */
    @PostMapping("/bookings/{id}/actions")
    public BookingDto action(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                             @Valid @RequestBody StatusActionRequest request) {
        return bookingService.applyAction(me, id, request);
    }

    @PostMapping("/bookings/{id}/payments")
    public BookingDto recordPayment(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                                    @Valid @RequestBody RecordPaymentRequest request) {
        return paymentService.recordDeskPayment(me, id, request);
    }

    @PostMapping("/bookings/{id}/refunds")
    public BookingDto refund(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                             @Valid @RequestBody RefundRequest request) {
        return paymentService.refund(me, id, request);
    }

    @PostMapping("/bookings/{id}/refund-request/dismiss")
    public BookingDto dismissRefund(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                                    @Valid @RequestBody(required = false) CancelRequest request) {
        return paymentService.dismissRefundRequest(me, id, request == null ? null : request.reason());
    }
}

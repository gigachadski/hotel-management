package hotel.booking;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import hotel.auth.AuthenticatedUser;
import hotel.booking.BookingDtos.BookingDetailsDto;
import hotel.booking.BookingDtos.BookingDto;
import hotel.booking.BookingDtos.CancelRequest;
import hotel.booking.BookingDtos.CreateBookingRequest;
import hotel.booking.BookingDtos.PayResponse;
import hotel.payment.PaymentService;

import java.util.List;

/**
 * Бронювання в особистому кабінеті гостя: створення, перегляд, оплата, скасування.
 */
@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;
    private final PaymentService paymentService;

    public BookingController(BookingService bookingService, PaymentService paymentService) {
        this.bookingService = bookingService;
        this.paymentService = paymentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingDto create(@AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody CreateBookingRequest request) {
        return bookingService.createOnline(me, request);
    }

    @GetMapping
    public List<BookingDto> list(@AuthenticationPrincipal AuthenticatedUser me) {
        return bookingService.listForGuest(me);
    }

    @GetMapping("/{id}")
    public BookingDetailsDto get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id) {
        return bookingService.getForGuest(me, id);
    }

    @PostMapping("/{id}/cancel")
    public BookingDto cancel(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                             @Valid @RequestBody(required = false) CancelRequest request) {
        return bookingService.cancelByGuest(me, id, request == null ? null : request.reason());
    }

    /** Ініціювання онлайн-оплати: повертає адресу сторінки платіжного шлюзу. */
    @PostMapping("/{id}/pay")
    public PayResponse pay(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id) {
        return paymentService.startOnlinePayment(me, id);
    }
}

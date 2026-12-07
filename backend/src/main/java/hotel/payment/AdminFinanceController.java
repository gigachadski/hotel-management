package hotel.payment;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import hotel.booking.BookingDtos.BookingDto;
import hotel.common.PageResponse;
import hotel.payment.FinanceService.SummaryDto;
import hotel.payment.FinanceService.TransactionDto;

import java.time.LocalDate;
import java.util.List;

/**
 * Фінансовий контроль для адміністратора: транзакції, зведення, запити на повернення.
 */
@RestController
@RequestMapping("/api/admin/finance")
public class AdminFinanceController {

    private final FinanceService financeService;

    public AdminFinanceController(FinanceService financeService) {
        this.financeService = financeService;
    }

    @GetMapping("/transactions")
    public PageResponse<TransactionDto> transactions(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Payment.Type type,
            @RequestParam(required = false) Payment.Status status,
            @RequestParam(required = false) Payment.Method method,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return financeService.transactions(from, to, type, status, method, page, size);
    }

    @GetMapping("/summary")
    public SummaryDto summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return financeService.summary(from, to);
    }

    @GetMapping("/refund-requests")
    public List<BookingDto> refundRequests() {
        return financeService.refundRequests();
    }
}

package hotel.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import hotel.auth.AuthenticatedUser;
import hotel.booking.BookingDtos.PaymentStatusDto;
import hotel.common.ApiException;
import hotel.payment.gateway.GatewayCallback;
import hotel.payment.gateway.PaymentGateway;

import java.util.UUID;

/**
 * Взаємодія з платіжним шлюзом: прийом серверних сповіщень та перевірка статусу платежу.
 */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    private final PaymentService paymentService;
    private final PaymentGateway gateway;

    public PaymentController(PaymentService paymentService, PaymentGateway gateway) {
        this.paymentService = paymentService;
        this.gateway = gateway;
    }

    /**
     * Webhook платіжного шлюзу. Запит приймається лише з коректним HMAC-підписом,
     * що унеможливлює підробку підтвердження оплати.
     */
    @PostMapping("/webhook")
    public ResponseEntity<Void> webhook(@RequestHeader(name = "X-Gateway-Signature", required = false) String signature,
                                        @RequestBody GatewayCallback callback) {
        if (!gateway.verifySignature(callback, signature)) {
            log.warn("Відхилено webhook з некоректним підписом (сесія {})", callback.sessionId());
            throw ApiException.unauthorized("INVALID_SIGNATURE", "Некоректний підпис");
        }
        paymentService.handleCallback(callback);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{paymentId}")
    public PaymentStatusDto status(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID paymentId) {
        return paymentService.getStatus(me, paymentId);
    }
}

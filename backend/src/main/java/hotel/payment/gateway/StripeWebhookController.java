package hotel.payment.gateway;

import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import hotel.common.ApiException;
import hotel.payment.PaymentService;

import java.util.Set;

/**
 * Webhook Stripe. Запит приймається лише з коректним підписом {@code Stripe-Signature}
 * (HMAC-SHA256 від сирого тіла з секретом whsec_…, з перевіркою часу для захисту від повторів).
 * Налаштування: Stripe Dashboard → Developers → Webhooks → {@code <адреса сайту>/api/payments/stripe/webhook},
 * події {@code checkout.session.*}; локально — {@code stripe listen --forward-to localhost:8080/api/payments/stripe/webhook}.
 */
@RestController
@RequestMapping("/api/payments/stripe")
@ConditionalOnProperty(prefix = "app.payment", name = "gateway", havingValue = "stripe")
public class StripeWebhookController {

    private static final Logger log = LoggerFactory.getLogger(StripeWebhookController.class);

    private static final Set<String> SESSION_EVENTS = Set.of(
            "checkout.session.completed",
            "checkout.session.async_payment_succeeded",
            "checkout.session.async_payment_failed",
            "checkout.session.expired");

    private final StripePaymentGateway gateway;
    private final PaymentService paymentService;

    public StripeWebhookController(StripePaymentGateway gateway, PaymentService paymentService) {
        this.gateway = gateway;
        this.paymentService = paymentService;
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> webhook(@RequestHeader(name = "Stripe-Signature", required = false) String signature,
                                        @RequestBody String payload) {
        String secret = gateway.webhookSecret();
        if (secret == null || secret.isBlank() || signature == null) {
            throw ApiException.unauthorized("INVALID_SIGNATURE", "Некоректний підпис");
        }
        Event event;
        try {
            event = Webhook.constructEvent(payload, signature, secret);
        } catch (SignatureVerificationException e) {
            log.warn("Відхилено webhook Stripe з некоректним підписом: {}", e.getMessage());
            throw ApiException.unauthorized("INVALID_SIGNATURE", "Некоректний підпис");
        } catch (RuntimeException e) {
            throw ApiException.badRequest("INVALID_PAYLOAD", "Некоректне тіло запиту");
        }
        if (!SESSION_EVENTS.contains(event.getType())) {
            return ResponseEntity.ok().build(); // інші події нас не цікавлять, але Stripe має отримати 2xx
        }
        if (!(sessionOf(event) instanceof Session session) || session.getId() == null) {
            throw ApiException.badRequest("INVALID_PAYLOAD", "Подія не містить сесії оплати");
        }
        String sessionId = session.getId();
        log.info("Stripe: подія {} для сесії {}", event.getType(), sessionId);
        paymentService.handleSessionEvent(sessionId);
        return ResponseEntity.ok().build();
    }

    /**
     * Об'єкт події. Якщо версія API endpoint у Stripe відрізняється від версії бібліотеки, безпечна десеріалізація
     * повертає порожнє значення — тоді десеріалізуємо примусово: нам потрібен лише ідентифікатор сесії,
     * а актуальний стан однаково звіряється запитом до API.
     */
    private static StripeObject sessionOf(Event event) {
        EventDataObjectDeserializer data = event.getDataObjectDeserializer();
        return data.getObject().orElseGet(() -> {
            try {
                return data.deserializeUnsafe();
            } catch (EventDataObjectDeserializationException e) {
                return null;
            }
        });
    }
}

package hotel.payment.gateway;

import com.stripe.net.Webhook;
import org.junit.jupiter.api.Test;
import hotel.common.ApiException;
import hotel.config.AppProperties;
import hotel.payment.PaymentService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Перетворення сум і перевірка підпису webhook Stripe (без звернень до API Stripe). */
class StripeGatewayTest {

    private static final String WEBHOOK_SECRET = "whsec_unit_test_secret";

    private final StripePaymentGateway gateway = new StripePaymentGateway(new AppProperties("http://localhost",
            null, null, null, null, null,
            new AppProperties.Payment("stripe", null, null, Duration.ofMinutes(30),
                    new AppProperties.Stripe("sk_test_unit_test_key", WEBHOOK_SECRET)),
            null, null, null, null, null), Clock.systemUTC());
    private final PaymentService paymentService = mock(PaymentService.class);
    private final StripeWebhookController controller = new StripeWebhookController(gateway, paymentService);

    @Test
    void convertsAmountsToMinorUnitsAndBack() {
        assertThat(StripePaymentGateway.toMinorUnits(new BigDecimal("7160.00"))).isEqualTo(716000L);
        assertThat(StripePaymentGateway.toMinorUnits(new BigDecimal("0.5"))).isEqualTo(50L);
        assertThat(StripePaymentGateway.fromMinorUnits(716050L)).isEqualByComparingTo("7160.50");
    }

    @Test
    void acceptsSignedCheckoutEvent() throws Exception {
        String payload = event("checkout.session.completed", "cs_test_123");
        controller.webhook(sign(payload, WEBHOOK_SECRET), payload);
        verify(paymentService).handleSessionEvent("cs_test_123");
    }

    @Test
    void rejectsForgedSignature() throws Exception {
        String payload = event("checkout.session.completed", "cs_test_123");
        assertThatThrownBy(() -> controller.webhook(sign(payload, "whsec_attacker"), payload))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> controller.webhook(null, payload)).isInstanceOf(ApiException.class);
        verify(paymentService, never()).handleSessionEvent(anyString());
    }

    @Test
    void rejectsTamperedPayload() throws Exception {
        String payload = event("checkout.session.completed", "cs_test_123");
        String signature = sign(payload, WEBHOOK_SECRET);
        String tampered = payload.replace("cs_test_123", "cs_test_999");
        assertThatThrownBy(() -> controller.webhook(signature, tampered)).isInstanceOf(ApiException.class);
        verify(paymentService, never()).handleSessionEvent(anyString());
    }

    @Test
    void ignoresUnrelatedEvents() throws Exception {
        String payload = event("customer.created", "cus_123");
        controller.webhook(sign(payload, WEBHOOK_SECRET), payload);
        verify(paymentService, never()).handleSessionEvent(anyString());
    }

    private static String event(String type, String objectId) {
        return """
                {"id":"evt_test_1","object":"event","type":"%s","api_version":"%s",
                 "data":{"object":{"id":"%s","object":"checkout.session"}}}
                """.formatted(type, com.stripe.Stripe.API_VERSION, objectId);
    }

    /** Заголовок Stripe-Signature: t=<час>,v1=HMAC-SHA256(secret, "<час>.<тіло>"). */
    private static String sign(String payload, String secret) throws Exception {
        long timestamp = Webhook.Util.getTimeNow();
        return "t=" + timestamp + ",v1=" + Webhook.Util.computeHmacSha256(secret, timestamp + "." + payload);
    }
}

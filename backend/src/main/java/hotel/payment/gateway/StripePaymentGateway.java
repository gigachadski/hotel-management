package hotel.payment.gateway;

import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.Charge;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import com.stripe.param.checkout.SessionRetrieveParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import hotel.common.ApiException;
import hotel.config.AppProperties;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;

/**
 * Платіжний шлюз Stripe (Checkout Sessions).
 * <p>
 * Гість оплачує на захищеній сторінці checkout.stripe.com — дані картки сервер готелю не отримує.
 * Результат приходить подією webhook ({@code checkout.session.*}, підпис перевіряє {@link StripeWebhookController}),
 * а також звіряється запитом до API під час повернення гостя на сайт.
 * Ідентифікатор транзакції — PaymentIntent ({@code pi_…}), за ним виконуються повернення коштів.
 * <p>
 * Тестовий режим вмикається ключем {@code sk_test_…}; картка 4242 4242 4242 4242 — успішна оплата,
 * 4000 0000 0000 0002 — відмова банку.
 */
@Component
@ConditionalOnProperty(prefix = "app.payment", name = "gateway", havingValue = "stripe")
public class StripePaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(StripePaymentGateway.class);

    /** Stripe приймає expires_at не раніше ніж через 30 хвилин після створення сесії. */
    private static final Duration MIN_SESSION_TTL = Duration.ofMinutes(31);

    private final StripeClient client;
    private final AppProperties properties;
    private final Clock clock;

    public StripePaymentGateway(AppProperties properties, Clock clock) {
        AppProperties.Stripe stripe = properties.payment().stripe();
        if (stripe == null || stripe.secretKey() == null || stripe.secretKey().isBlank()) {
            throw new IllegalStateException("Для app.payment.gateway=stripe потрібен секретний ключ STRIPE_SECRET_KEY");
        }
        if (stripe.webhookSecret() == null || stripe.webhookSecret().isBlank()) {
            log.warn("STRIPE_WEBHOOK_SECRET не задано: webhook Stripe відхилятимуться, "
                    + "оплати підтверджуватимуться лише звіркою при поверненні гостя та планувальником");
        }
        if (stripe.secretKey().startsWith("sk_live_")) {
            log.warn("Stripe працює в БОЙОВОМУ режимі (sk_live_): з карток списуються реальні кошти");
        }
        this.client = new StripeClient(stripe.secretKey());
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "stripe";
    }

    @Override
    public CheckoutSession createCheckout(CheckoutRequest request) {
        Duration ttl = properties.payment().sessionTtl().compareTo(MIN_SESSION_TTL) < 0
                ? MIN_SESSION_TTL : properties.payment().sessionTtl();
        String separator = request.returnUrl().contains("?") ? "&" : "?";
        SessionCreateParams.Builder params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .setClientReferenceId(request.merchantReference())
                .putMetadata("merchant_reference", request.merchantReference())
                .setSuccessUrl(request.returnUrl() + separator + "payment=" + request.merchantReference())
                .setCancelUrl(request.cancelUrl())
                .setExpiresAt(clock.instant().plus(ttl).getEpochSecond())
                .setLocale(SessionCreateParams.Locale.AUTO)
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency(request.currency().toLowerCase(Locale.ROOT))
                                .setUnitAmount(toMinorUnits(request.amount()))
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName(request.merchantName())
                                        .setDescription(request.description())
                                        .build())
                                .build())
                        .build())
                .setPaymentIntentData(SessionCreateParams.PaymentIntentData.builder()
                        .setDescription(request.description())
                        .putMetadata("merchant_reference", request.merchantReference())
                        .build());
        if (request.customerEmail() != null && !request.customerEmail().isBlank()) {
            params.setCustomerEmail(request.customerEmail());
        }
        try {
            // ключ ідемпотентності: повтор запиту не створить другу сесію для того самого платежу
            Session session = client.v1().checkout().sessions().create(params.build(),
                    RequestOptions.builder().setIdempotencyKey("checkout-" + request.merchantReference()).build());
            log.info("[stripe] Створено сесію {} для платежу {}", session.getId(), request.merchantReference());
            return new CheckoutSession(session.getId(), session.getUrl());
        } catch (StripeException e) {
            log.error("[stripe] Не вдалося створити сесію оплати: {}", e.getMessage());
            throw ApiException.unavailable("PAYMENT_GATEWAY_UNAVAILABLE",
                    "Платіжна система тимчасово недоступна. Спробуйте пізніше.");
        }
    }

    @Override
    public GatewayResult fetchStatus(String sessionId) {
        Session session;
        try {
            session = client.v1().checkout().sessions().retrieve(sessionId, SessionRetrieveParams.builder()
                    .addExpand("payment_intent.latest_charge")
                    .build());
        } catch (StripeException e) {
            // недоступність Stripe не означає відмову — спробуємо звірити пізніше
            log.warn("[stripe] Не вдалося отримати статус сесії {}: {}", sessionId, e.getMessage());
            return new GatewayResult(sessionId, null, GatewayStatus.PENDING, null, null, null, null, null);
        }
        String reference = session.getClientReferenceId();
        BigDecimal amount = session.getAmountTotal() == null ? null : fromMinorUnits(session.getAmountTotal());
        String currency = session.getCurrency() == null ? null : session.getCurrency().toUpperCase(Locale.ROOT);
        PaymentIntent intent = session.getPaymentIntentObject();

        if ("paid".equals(session.getPaymentStatus())) {
            return new GatewayResult(session.getId(), reference, GatewayStatus.SUCCEEDED, session.getPaymentIntent(),
                    amount, currency, cardLast4(intent), null);
        }
        if ("expired".equals(session.getStatus())) {
            String reason = intent != null && intent.getLastPaymentError() != null
                    ? intent.getLastPaymentError().getMessage() : "Час на оплату минув";
            return new GatewayResult(session.getId(), reference, GatewayStatus.FAILED, session.getPaymentIntent(),
                    amount, currency, cardLast4(intent), reason);
        }
        // open — гість ще на сторінці оплати; complete + unpaid — асинхронний метод оплати в обробці
        return new GatewayResult(session.getId(), reference, GatewayStatus.PENDING, session.getPaymentIntent(),
                amount, currency, null, null);
    }

    @Override
    public RefundResult refund(String transactionId, BigDecimal amount, String reason) {
        if (transactionId == null || !transactionId.startsWith("pi_")) {
            return new RefundResult(false, null, "Транзакцію Stripe не знайдено");
        }
        try {
            Refund refund = client.v1().refunds().create(RefundCreateParams.builder()
                    .setPaymentIntent(transactionId)
                    .setAmount(toMinorUnits(amount))
                    .setReason(RefundCreateParams.Reason.REQUESTED_BY_CUSTOMER)
                    .putMetadata("comment", reason == null ? "" : truncate(reason, 450))
                    .build());
            if ("failed".equals(refund.getStatus()) || "canceled".equals(refund.getStatus())) {
                return new RefundResult(false, refund.getId(), "Stripe відхилив повернення: " + refund.getFailureReason());
            }
            log.info("[stripe] Повернення {} за {} ({}, {})", amount, transactionId, refund.getId(), refund.getStatus());
            return new RefundResult(true, refund.getId(), "OK");
        } catch (StripeException e) {
            log.warn("[stripe] Повернення за {} не виконано: {}", transactionId, e.getMessage());
            String message = e.getStripeError() == null ? e.getMessage() : e.getStripeError().getMessage();
            return new RefundResult(false, null, "Stripe відхилив повернення: " + message);
        }
    }

    /** Сповіщення формату тестового шлюзу не приймаються: Stripe надсилає власні події, див. {@link StripeWebhookController}. */
    @Override
    public boolean verifySignature(GatewayCallback callback, String signature) {
        return false;
    }

    @Override
    public void expireCheckout(String sessionId) {
        try {
            Session session = client.v1().checkout().sessions().retrieve(sessionId);
            if ("open".equals(session.getStatus())) {
                client.v1().checkout().sessions().expire(sessionId);
            }
        } catch (StripeException e) {
            // не критично: якщо стару сесію все ж оплатять, переплату буде виявлено й запропоновано повернути
            log.warn("[stripe] Не вдалося анулювати сесію {}: {}", sessionId, e.getMessage());
        }
    }

    /** Секрет підпису webhook (whsec_…). */
    public String webhookSecret() {
        return properties.payment().stripe().webhookSecret();
    }

    private static String cardLast4(PaymentIntent intent) {
        if (intent == null) {
            return null;
        }
        Charge charge = intent.getLatestChargeObject();
        if (charge == null || charge.getPaymentMethodDetails() == null || charge.getPaymentMethodDetails().getCard() == null) {
            return null;
        }
        return charge.getPaymentMethodDetails().getCard().getLast4();
    }

    /** Сума в найменших одиницях валюти (копійки для UAH). */
    static long toMinorUnits(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    static BigDecimal fromMinorUnits(long amount) {
        return BigDecimal.valueOf(amount).movePointLeft(2).setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}

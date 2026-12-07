package hotel.payment.gateway;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import hotel.common.Tokens;
import hotel.config.AppProperties;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Тестовий (sandbox) платіжний шлюз, що імітує роботу зовнішньої платіжної системи:
 * хостингова сторінка оплати, авторизація картки, webhook з HMAC-підписом, звірка статусу та повернення коштів.
 * <p>
 * Стан шлюзу зберігається в окремій таблиці {@code gateway_sandbox_sessions} і не залежить від
 * доменної моделі готелю — взаємодія відбувається лише через інтерфейс {@link PaymentGateway}.
 * <p>
 * Тестові картки: 4242 4242 4242 4242 — успішна оплата; 4000 0000 0000 0002 — відмова банку;
 * 4000 0000 0000 9995 — недостатньо коштів. Будь-яка інша картка з коректною контрольною сумою — успіх.
 */
@ConditionalOnProperty(prefix = "app.payment", name = "gateway", havingValue = "sandbox", matchIfMissing = true)
@Component
public class SandboxPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(SandboxPaymentGateway.class);

    public static final String DECLINED_CARD = "4000000000000002";
    public static final String INSUFFICIENT_FUNDS_CARD = "4000000000009995";

    private final JdbcClient jdbc;
    private final AppProperties properties;
    private final Clock clock;
    private final RestClient restClient;

    public SandboxPaymentGateway(JdbcClient jdbc, AppProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
        this.restClient = RestClient.create();
    }

    @Override
    public String name() {
        return "sandbox";
    }

    @Override
    public CheckoutSession createCheckout(CheckoutRequest request) {
        String id = "cs_" + Tokens.randomToken(18);
        Instant now = clock.instant();
        jdbc.sql("""
                        INSERT INTO gateway_sandbox_sessions
                        (id, merchant_reference, amount, currency, description, merchant_name, return_url, callback_url,
                         status, created_at, expires_at)
                        VALUES (:id, :ref, :amount, :currency, :description, :merchant, :returnUrl, :callbackUrl,
                                'CREATED', :now, :expires)
                        """)
                .param("id", id)
                .param("ref", request.merchantReference())
                .param("amount", request.amount())
                .param("currency", request.currency())
                .param("description", request.description())
                .param("merchant", request.merchantName())
                .param("returnUrl", request.returnUrl())
                .param("callbackUrl", request.callbackUrl())
                .param("now", Timestamp.from(now))
                .param("expires", Timestamp.from(now.plus(properties.payment().sessionTtl())))
                .update();
        return new CheckoutSession(id, properties.publicUrl() + "/gateway/checkout/" + id);
    }

    @Override
    public GatewayResult fetchStatus(String sessionId) {
        SandboxSession s = find(sessionId).orElse(null);
        if (s == null) {
            return new GatewayResult(sessionId, null, GatewayStatus.FAILED, null, null, null, null, "Сесію не знайдено");
        }
        return toResult(s);
    }

    @Override
    public RefundResult refund(String transactionId, BigDecimal amount, String reason) {
        int updated = jdbc.sql("""
                        UPDATE gateway_sandbox_sessions SET refunded_amount = refunded_amount + :amount
                        WHERE transaction_id = :tx AND status = 'SUCCEEDED' AND refunded_amount + :amount <= amount
                        """)
                .param("amount", amount)
                .param("tx", transactionId)
                .update();
        if (updated == 0) {
            return new RefundResult(false, null, "Шлюз відхилив повернення: транзакцію не знайдено або сума перевищує оплату");
        }
        String refundId = "re_" + Tokens.randomToken(12);
        log.info("[sandbox] Повернення {} за транзакцією {} ({})", amount, transactionId, refundId);
        return new RefundResult(true, refundId, "OK");
    }

    @Override
    public boolean verifySignature(GatewayCallback callback, String signature) {
        return HmacSigner.verify(properties.payment().callbackSecret(), callback.canonical(), signature);
    }

    // ---------- Операції хостингової сторінки оплати ----------

    public Optional<SandboxSession> find(String sessionId) {
        if (sessionId == null || !sessionId.matches("cs_[A-Za-z0-9_-]{10,40}")) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT * FROM gateway_sandbox_sessions WHERE id = :id")
                .param("id", sessionId)
                .query((rs, n) -> new SandboxSession(
                        rs.getString("id"),
                        rs.getString("merchant_reference"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency"),
                        rs.getString("description"),
                        rs.getString("merchant_name"),
                        rs.getString("return_url"),
                        rs.getString("callback_url"),
                        rs.getString("status"),
                        rs.getString("transaction_id"),
                        rs.getString("card_last4"),
                        rs.getString("failure_reason"),
                        rs.getTimestamp("expires_at").toInstant()))
                .optional();
    }

    /**
     * Обробляє дані картки з платіжної сторінки, фіксує результат і надсилає webhook магазину.
     */
    public SandboxSession authorize(SandboxSession session, String cardNumber) {
        String digits = cardNumber.replaceAll("\\D", "");
        String last4 = digits.substring(digits.length() - 4);
        String failure = switch (digits) {
            case DECLINED_CARD -> "Картку відхилено банком-емітентом";
            case INSUFFICIENT_FUNDS_CARD -> "Недостатньо коштів на рахунку";
            default -> null;
        };
        if (failure == null) {
            complete(session.id(), "SUCCEEDED", "tx_" + Tokens.randomToken(14), last4, null);
        } else {
            complete(session.id(), "FAILED", null, last4, failure);
        }
        SandboxSession updated = find(session.id()).orElseThrow();
        sendWebhook(updated);
        return updated;
    }

    public SandboxSession cancel(SandboxSession session) {
        complete(session.id(), "FAILED", null, null, "Оплату скасовано користувачем");
        SandboxSession updated = find(session.id()).orElseThrow();
        sendWebhook(updated);
        return updated;
    }

    public boolean isExpired(SandboxSession session) {
        return session.expiresAt().isBefore(clock.instant());
    }

    private void complete(String id, String status, String transactionId, String last4, String failure) {
        jdbc.sql("""
                        UPDATE gateway_sandbox_sessions
                        SET status = :status, transaction_id = :tx, card_last4 = :last4, failure_reason = :failure,
                            completed_at = :now
                        WHERE id = :id AND status = 'CREATED'
                        """)
                .param("status", status)
                .param("tx", transactionId)
                .param("last4", last4)
                .param("failure", failure)
                .param("now", Timestamp.from(clock.instant()))
                .param("id", id)
                .update();
    }

    /** Серверне сповіщення магазину про результат оплати (з HMAC-підписом). */
    private void sendWebhook(SandboxSession s) {
        GatewayResult result = toResult(s);
        GatewayCallback callback = new GatewayCallback(s.id(), s.merchantReference(), result.status().name(),
                s.transactionId(), s.amount(), s.currency(), s.cardLast4(), s.failureReason());
        String signature = HmacSigner.sign(properties.payment().callbackSecret(), callback.canonical());
        try {
            restClient.post()
                    .uri(s.callbackUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Gateway-Signature", signature)
                    .body(callback)
                    .retrieve()
                    .toBodilessEntity();
            log.info("[sandbox] Webhook для сесії {} доставлено ({})", s.id(), result.status());
        } catch (Exception e) {
            // магазин звірить статус самостійно під час повернення користувача
            log.warn("[sandbox] Не вдалося доставити webhook для сесії {}: {}", s.id(), e.getMessage());
        }
    }

    private GatewayResult toResult(SandboxSession s) {
        GatewayStatus status = switch (s.status()) {
            case "SUCCEEDED" -> GatewayStatus.SUCCEEDED;
            case "FAILED" -> GatewayStatus.FAILED;
            default -> isExpired(s) ? GatewayStatus.FAILED : GatewayStatus.PENDING;
        };
        String failure = status == GatewayStatus.FAILED && s.failureReason() == null
                ? "Час на оплату минув" : s.failureReason();
        return new GatewayResult(s.id(), s.merchantReference(), status, s.transactionId(), s.amount(), s.currency(),
                s.cardLast4(), failure);
    }

    /** Стан платіжної сесії тестового шлюзу. */
    public record SandboxSession(String id, String merchantReference, BigDecimal amount, String currency,
                                 String description, String merchantName, String returnUrl, String callbackUrl,
                                 String status, String transactionId, String cardLast4, String failureReason,
                                 Instant expiresAt) {
    }
}

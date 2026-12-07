package hotel.payment.gateway;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Тіло серверного сповіщення (webhook) від платіжного шлюзу.
 */
public record GatewayCallback(String sessionId, String merchantReference, String status, String transactionId,
                              BigDecimal amount, String currency, String cardLast4, String failureReason) {

    /** Канонічний рядок, що підписується HMAC-SHA256. */
    public String canonical() {
        return String.join("|",
                nullToEmpty(sessionId),
                nullToEmpty(merchantReference),
                nullToEmpty(status),
                nullToEmpty(transactionId),
                amount == null ? "" : amount.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                nullToEmpty(currency));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}

package hotel.payment.gateway;

import java.math.BigDecimal;

/**
 * Абстракція зовнішнього платіжного шлюзу (UC-04, FR-07).
 * <p>
 * Потік оплати: застосунок створює платіжну сесію ({@link #createCheckout}) і перенаправляє гостя
 * на захищену сторінку шлюзу. Дані картки вводяться лише на стороні шлюзу — сервер готелю їх не отримує.
 * Результат транзакції шлюз повідомляє серверним викликом (webhook) з HMAC-підписом,
 * а застосунок додатково може звіритися зі шлюзом через {@link #fetchStatus}.
 * <p>
 * Реалізації: {@link SandboxPaymentGateway} — вбудований тестовий шлюз, {@link StripePaymentGateway} — Stripe Checkout.
 * Активний шлюз обирається параметром {@code app.payment.gateway}.
 */
public interface PaymentGateway {

    String name();

    CheckoutSession createCheckout(CheckoutRequest request);

    GatewayResult fetchStatus(String sessionId);

    RefundResult refund(String transactionId, BigDecimal amount, String reason);

    boolean verifySignature(GatewayCallback callback, String signature);

    /** Анулює незавершену платіжну сесію (гість почав нову спробу оплати). */
    default void expireCheckout(String sessionId) {
    }

    /**
     * @param returnUrl адреса повернення після оплати (до неї додається {@code payment=<merchantReference>})
     * @param cancelUrl адреса, куди повертається гість, що відмовився від оплати на сторінці шлюзу
     */
    record CheckoutRequest(String merchantReference, BigDecimal amount, String currency, String description,
                           String merchantName, String customerEmail, String returnUrl, String cancelUrl,
                           String callbackUrl) {
    }

    record CheckoutSession(String sessionId, String redirectUrl) {
    }

    enum GatewayStatus { PENDING, SUCCEEDED, FAILED }

    record GatewayResult(String sessionId, String merchantReference, GatewayStatus status, String transactionId,
                         BigDecimal amount, String currency, String cardLast4, String failureReason) {
    }

    record RefundResult(boolean success, String refundId, String message) {
    }
}

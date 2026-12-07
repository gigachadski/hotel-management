package hotel.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

/**
 * Типізовані налаштування застосунку (префікс {@code app} у application.yml).
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String publicUrl,
        Hotel hotel,
        Security security,
        Booking booking,
        Pricing pricing,
        Housekeeping housekeeping,
        Payment payment,
        Mail mail,
        Storage storage,
        EmbeddedDb embeddedDb,
        Seed seed,
        Cors cors) {

    /** Загальна інформація про готель, що відображається гостям. */
    public record Hotel(String name, String description, String address, String phone, String email,
                        String timezone, String checkInTime, String checkOutTime, String currency) {
    }

    /** Параметри безпеки: JWT, блокування, 2FA, rate limiting. */
    public record Security(String jwtSecret, Duration accessTokenTtl, Duration refreshTokenTtl, Duration mfaTokenTtl,
                           boolean adminMfaRequired, int maxFailedLogins, Duration lockoutDuration,
                           Duration passwordResetTtl, boolean cookieSecure, RateLimit rateLimit) {
    }

    /** Ліміти запитів на хвилину з однієї IP-адреси для ендпоінтів автентифікації. */
    public record RateLimit(int loginPerMinute, int registerPerMinute, int passwordResetPerMinute, int mfaPerMinute) {
    }

    /** Правила бронювання та скасування. */
    public record Booking(Duration unpaidHold, int freeCancellationDays, int lateCancellationRefundPercent,
                          int maxNights, int maxAdvanceDays) {
    }

    public record Pricing(BigDecimal touristTaxPerGuestNight) {
    }

    public record Housekeeping(boolean inspectionRequired, String stayoverCron) {
    }

    /**
     * Платіжний шлюз: {@code sandbox} — вбудований тестовий, {@code stripe} — Stripe Checkout.
     */
    public record Payment(String gateway, String callbackSecret, String callbackUrl, Duration sessionTtl, Stripe stripe) {
    }

    /** Ключі Stripe: секретний ключ API (sk_test_… / sk_live_…) і секрет підпису webhook (whsec_…). */
    public record Stripe(String secretKey, String webhookSecret) {
    }

    public record Mail(String mode, String from, String outboxDir) {
    }

    public record Storage(String uploadDir) {
    }

    public record EmbeddedDb(boolean enabled, int port, String dataDir, String database, boolean cleanDataDir) {
    }

    public record Seed(boolean demoData, String adminEmail, String adminPassword,
                       String housekeeperEmail, String housekeeperPassword,
                       String guestEmail, String guestPassword) {
    }

    public record Cors(List<String> allowedOrigins) {
    }
}

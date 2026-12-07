package hotel.auth;

import org.springframework.stereotype.Service;
import hotel.common.Tokens;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.util.OptionalLong;

/**
 * Двофакторна автентифікація за алгоритмом TOTP (RFC 6238): HMAC-SHA1, 6 цифр, крок 30 секунд.
 * Сумісна з Google Authenticator, Microsoft Authenticator, Authy тощо.
 */
@Service
public class TotpService {

    private static final int DIGITS = 6;
    private static final int PERIOD_SECONDS = 30;
    /** Допустиме відхилення годинника: ±1 крок (±30 с). */
    private static final int WINDOW = 1;

    private final Clock clock;

    public TotpService(Clock clock) {
        this.clock = clock;
    }

    /** Генерує новий 160-бітний секрет у кодуванні Base32. */
    public String generateSecret() {
        return Base32.encode(Tokens.randomBytes(20));
    }

    /** URI для QR-коду застосунку-автентифікатора. */
    public String buildOtpAuthUri(String issuer, String account, String secret) {
        String label = URLEncoder.encode(issuer + ":" + account, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/" + label + "?secret=" + secret
                + "&issuer=" + URLEncoder.encode(issuer, StandardCharsets.UTF_8).replace("+", "%20")
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + PERIOD_SECONDS;
    }

    /**
     * Перевіряє код і повертає часовий крок, на якому він дійсний.
     *
     * @param lastUsedStep останній використаний крок (коди з кроком ≤ цього значення відхиляються)
     */
    public OptionalLong verify(String secret, String code, Long lastUsedStep) {
        if (secret == null || code == null || !code.matches("\\d{" + DIGITS + "}")) {
            return OptionalLong.empty();
        }
        byte[] key = Base32.decode(secret);
        long currentStep = clock.millis() / 1000 / PERIOD_SECONDS;
        for (int offset = -WINDOW; offset <= WINDOW; offset++) {
            long step = currentStep + offset;
            if (lastUsedStep != null && step <= lastUsedStep) {
                continue;
            }
            if (Tokens.constantTimeEquals(generate(key, step), code)) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    /** Поточний код (використовується в тестах). */
    public String currentCode(String secret) {
        return generate(Base32.decode(secret), clock.millis() / 1000 / PERIOD_SECONDS);
    }

    static String generate(byte[] key, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            int otp = binary % (int) Math.pow(10, DIGITS);
            return String.format("%0" + DIGITS + "d", otp);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA1 недоступний", e);
        }
    }

    /** Мінімальна реалізація Base32 (RFC 4648) без доповнення. */
    static final class Base32 {
        private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

        private Base32() {
        }

        static String encode(byte[] data) {
            StringBuilder sb = new StringBuilder();
            int buffer = 0;
            int bits = 0;
            for (byte b : data) {
                buffer = (buffer << 8) | (b & 0xff);
                bits += 8;
                while (bits >= 5) {
                    sb.append(ALPHABET.charAt((buffer >> (bits - 5)) & 0x1f));
                    bits -= 5;
                }
            }
            if (bits > 0) {
                sb.append(ALPHABET.charAt((buffer << (5 - bits)) & 0x1f));
            }
            return sb.toString();
        }

        static byte[] decode(String text) {
            String clean = text.replace("=", "").replace(" ", "").toUpperCase();
            ByteBuffer out = ByteBuffer.allocate(clean.length() * 5 / 8);
            int buffer = 0;
            int bits = 0;
            for (char c : clean.toCharArray()) {
                int value = ALPHABET.indexOf(c);
                if (value < 0) {
                    throw new IllegalArgumentException("Некоректний символ Base32: " + c);
                }
                buffer = (buffer << 5) | value;
                bits += 5;
                if (bits >= 8) {
                    out.put((byte) ((buffer >> (bits - 8)) & 0xff));
                    bits -= 8;
                }
            }
            return out.array();
        }
    }
}

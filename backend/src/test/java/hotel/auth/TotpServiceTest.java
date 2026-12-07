package hotel.auth;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевірка реалізації TOTP за тестовими векторами RFC 6238 (HMAC-SHA1).
 */
class TotpServiceTest {

    private static final byte[] RFC_KEY = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void matchesRfc6238TestVectors() {
        // RFC 6238, додаток B: 8-значні коди; останні 6 цифр відповідають 6-значному коду
        assertThat(TotpService.generate(RFC_KEY, 59 / 30)).isEqualTo("287082");
        assertThat(TotpService.generate(RFC_KEY, 1111111109L / 30)).isEqualTo("081804");
        assertThat(TotpService.generate(RFC_KEY, 1234567890L / 30)).isEqualTo("005924");
    }

    @Test
    void verifiesCodeAndRejectsReplay() {
        Clock clock = Clock.fixed(Instant.ofEpochSecond(1_800_000_000L), ZoneOffset.UTC);
        TotpService totp = new TotpService(clock);
        String secret = totp.generateSecret();
        String code = totp.currentCode(secret);

        var step = totp.verify(secret, code, null);
        assertThat(step).isPresent();
        // той самий код не можна використати повторно
        assertThat(totp.verify(secret, code, step.getAsLong())).isEmpty();
        assertThat(totp.verify(secret, "000000".equals(code) ? "111111" : "000000", null)).isEmpty();
    }

    @Test
    void base32RoundTrip() {
        byte[] data = {0, 1, 2, (byte) 250, (byte) 255, 42, 17, 99, 100, 7};
        assertThat(TotpService.Base32.decode(TotpService.Base32.encode(data))).isEqualTo(data);
    }
}

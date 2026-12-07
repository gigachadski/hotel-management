package hotel.auth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Обмеження частоти запитів до ендпоінтів автентифікації (захист від перебору паролів). */
class RateLimiterTest {

    private final RateLimiter limiter = new RateLimiter();

    @Test
    void allowsRequestsWithinLimitAndRejectsTheNextOne() {
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryAcquire("10.0.0.1|/api/auth/login", 5)).isZero();
        }
        long retryAfter = limiter.tryAcquire("10.0.0.1|/api/auth/login", 5);
        // кошик поповнюється на 5 спроб за хвилину — наступна стане доступною приблизно через 12 с
        assertThat(retryAfter).isBetween(1L, 12L);
    }

    @Test
    void limitsAreCountedSeparatelyPerClientAndEndpoint() {
        for (int i = 0; i < 3; i++) {
            limiter.tryAcquire("10.0.0.1|/api/auth/login", 3);
        }
        assertThat(limiter.tryAcquire("10.0.0.1|/api/auth/login", 3)).isPositive();
        assertThat(limiter.tryAcquire("10.0.0.2|/api/auth/login", 3)).isZero();
        assertThat(limiter.tryAcquire("10.0.0.1|/api/auth/register", 3)).isZero();
    }

    @Test
    void resetClearsAllCounters() {
        limiter.tryAcquire("k", 1);
        assertThat(limiter.tryAcquire("k", 1)).isPositive();
        limiter.reset();
        assertThat(limiter.tryAcquire("k", 1)).isZero();
    }
}

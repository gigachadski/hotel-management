package hotel.auth;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Обмеження частоти запитів (rate limiting) за алгоритмом «маркерного кошика» (token bucket).
 * Використовується для захисту ендпоінтів автентифікації від перебору паролів (brute-force).
 */
@Component
public class RateLimiter {

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /**
     * Спроба отримати дозвіл на виконання запиту.
     *
     * @param key             ключ (наприклад, IP-адреса + ендпоінт)
     * @param limitPerMinute  ємність кошика та швидкість поповнення за хвилину
     * @return 0 — запит дозволено, інакше кількість секунд до наступної спроби
     */
    public long tryAcquire(String key, int limitPerMinute) {
        Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket(limitPerMinute));
        return bucket.tryConsume(limitPerMinute, System.nanoTime());
    }

    /** Очищення неактивних кошиків, щоб уникнути необмеженого росту пам'яті. */
    @Scheduled(fixedDelay = 300_000)
    public void cleanup() {
        long now = System.nanoTime();
        buckets.entrySet().removeIf(e -> e.getValue().idleFor(now) > 600_000_000_000L);
    }

    public void reset() {
        buckets.clear();
    }

    private static final class Bucket {
        private double tokens;
        private long lastRefill;

        Bucket(int capacity) {
            this.tokens = capacity;
            this.lastRefill = System.nanoTime();
        }

        synchronized long tryConsume(int capacity, long now) {
            double refillPerNano = capacity / 60_000_000_000d;
            tokens = Math.min(capacity, tokens + (now - lastRefill) * refillPerNano);
            lastRefill = now;
            if (tokens >= 1) {
                tokens -= 1;
                return 0;
            }
            double nanosToNext = (1 - tokens) / refillPerNano;
            return Math.max(1, (long) Math.ceil(nanosToNext / 1_000_000_000d));
        }

        synchronized long idleFor(long now) {
            return now - lastRefill;
        }
    }
}

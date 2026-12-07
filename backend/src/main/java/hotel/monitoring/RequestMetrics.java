package hotel.monitoring;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;

/**
 * Легковагове накопичення показників продуктивності HTTP API у пам'яті
 * (кількість запитів, середній та максимальний час відповіді, кількість помилок по кожному ендпоінту).
 * Дані відображаються адміністратору на сторінці «Стан системи».
 */
@Component
public class RequestMetrics {

    private final Map<String, EndpointStats> stats = new ConcurrentHashMap<>();
    private final LongAdder totalRequests = new LongAdder();
    private final LongAdder totalErrors = new LongAdder();
    private final LongAdder totalClientErrors = new LongAdder();
    private final AtomicLong startedAt = new AtomicLong(System.currentTimeMillis());

    public void record(String endpoint, int status, long durationMs) {
        totalRequests.increment();
        if (status >= 500) {
            totalErrors.increment();
        } else if (status >= 400) {
            totalClientErrors.increment();
        }
        stats.computeIfAbsent(endpoint, k -> new EndpointStats()).record(status, durationMs);
    }

    public long totalRequests() {
        return totalRequests.sum();
    }

    public long totalServerErrors() {
        return totalErrors.sum();
    }

    public long totalClientErrors() {
        return totalClientErrors.sum();
    }

    public long startedAt() {
        return startedAt.get();
    }

    /** Найповільніші ендпоінти за середнім часом відповіді. */
    public List<EndpointSnapshot> topEndpoints(int limit) {
        return stats.entrySet().stream()
                .map(e -> e.getValue().snapshot(e.getKey()))
                .sorted(Comparator.comparingDouble(EndpointSnapshot::avgMs).reversed())
                .limit(limit)
                .toList();
    }

    public double overallAverageMs() {
        long count = 0;
        long total = 0;
        for (EndpointStats s : stats.values()) {
            count += s.count.sum();
            total += s.totalMs.sum();
        }
        return count == 0 ? 0 : (double) total / count;
    }

    public record EndpointSnapshot(String endpoint, long count, double avgMs, long maxMs, long errors) {
    }

    private static final class EndpointStats {
        private final LongAdder count = new LongAdder();
        private final LongAdder totalMs = new LongAdder();
        private final LongAdder errors = new LongAdder();
        private final LongAccumulator maxMs = new LongAccumulator(Math::max, 0);

        void record(int status, long durationMs) {
            count.increment();
            totalMs.add(durationMs);
            maxMs.accumulate(durationMs);
            if (status >= 500) {
                errors.increment();
            }
        }

        EndpointSnapshot snapshot(String endpoint) {
            long c = count.sum();
            return new EndpointSnapshot(endpoint, c, c == 0 ? 0 : (double) totalMs.sum() / c, maxMs.get(), errors.sum());
        }
    }
}

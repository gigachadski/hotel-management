package hotel.monitoring;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Централізований журнал останніх серверних помилок API (кільцевий буфер у пам'яті).
 * Повні стеки викликів записуються у файл logs/hotel-errors.log, а тут зберігається
 * коротка інформація для швидкого перегляду адміністратором.
 */
@Component
public class ErrorLog {

    private static final int CAPACITY = 100;

    private final Deque<Entry> entries = new ArrayDeque<>(CAPACITY);

    public synchronized void add(String requestId, String method, String path, Throwable error) {
        if (entries.size() == CAPACITY) {
            entries.removeLast();
        }
        String message = error.getMessage() == null ? "" : error.getMessage();
        if (message.length() > 300) {
            message = message.substring(0, 300) + "…";
        }
        entries.addFirst(new Entry(Instant.now(), requestId, method, path, error.getClass().getSimpleName(), message));
    }

    public synchronized List<Entry> recent(int limit) {
        return new ArrayList<>(entries).subList(0, Math.min(limit, entries.size()));
    }

    public synchronized int size() {
        return entries.size();
    }

    public record Entry(Instant timestamp, String requestId, String method, String path, String exception,
                        String message) {
    }
}

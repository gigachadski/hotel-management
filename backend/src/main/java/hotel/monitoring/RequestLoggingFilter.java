package hotel.monitoring;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.UUID;

/**
 * Фільтр, що присвоює кожному запиту ідентифікатор (X-Request-Id), журналює запити до API
 * з часом виконання та накопичує метрики продуктивності.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";
    private static final long SLOW_REQUEST_MS = 1000;
    private static final Logger log = LoggerFactory.getLogger("http");

    private final RequestMetrics metrics;

    public RequestLoggingFilter(RequestMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(REQUEST_ID_HEADER);
        String requestId = incoming != null && incoming.matches("[A-Za-z0-9-]{8,64}")
                ? incoming : UUID.randomUUID().toString().substring(0, 13);
        MDC.put(MDC_KEY, requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - start) / 1_000_000;
            String uri = request.getRequestURI();
            if (uri.startsWith("/api/")) {
                Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                String endpoint = request.getMethod() + " " + (pattern != null ? pattern : uri);
                int status = response.getStatus();
                metrics.record(endpoint, status, durationMs);
                if (durationMs >= SLOW_REQUEST_MS) {
                    log.warn("Повільний запит {} {} -> {} ({} мс)", request.getMethod(), uri, status, durationMs);
                } else {
                    log.info("{} {} -> {} ({} мс)", request.getMethod(), uri, status, durationMs);
                }
            }
            MDC.remove(MDC_KEY);
        }
    }
}

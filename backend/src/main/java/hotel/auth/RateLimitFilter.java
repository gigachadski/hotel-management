package hotel.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import hotel.config.AppProperties;

import java.io.IOException;
import java.util.Map;

/**
 * Фільтр rate limiting для ендпоінтів автентифікації (захист від brute-force атак).
 * При перевищенні ліміту повертає HTTP 429 із заголовком Retry-After.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final RateLimiter rateLimiter;
    private final Map<String, Integer> limits;

    public RateLimitFilter(RateLimiter rateLimiter, AppProperties.RateLimit config) {
        this.rateLimiter = rateLimiter;
        this.limits = Map.of(
                "/api/auth/login", config.loginPerMinute(),
                "/api/auth/login/mfa", config.mfaPerMinute(),
                "/api/auth/register", config.registerPerMinute(),
                "/api/auth/password/forgot", config.passwordResetPerMinute(),
                "/api/auth/password/reset", config.passwordResetPerMinute());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !limits.containsKey(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        String key = request.getRemoteAddr() + "|" + path;
        long retryAfter = rateLimiter.tryAcquire(key, limits.get(path));
        if (retryAfter > 0) {
            log.warn("Перевищено ліміт запитів: {} з {}", path, request.getRemoteAddr());
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", String.valueOf(retryAfter));
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"status\":429,\"code\":\"TOO_MANY_REQUESTS\",\"message\":"
                    + "\"Забагато спроб. Повторіть через " + retryAfter + " с.\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}

package hotel.auth;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.common.ApiException;
import hotel.common.Tokens;
import hotel.config.AppProperties;
import hotel.user.User;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Керування сесіями користувачів (refresh-токенами).
 * Refresh-токен — випадковий 256-бітний рядок, у БД зберігається лише його SHA-256 хеш.
 */
@Service
public class SessionService {

    private final UserSessionRepository repository;
    private final Duration refreshTtl;
    private final Clock clock;

    public SessionService(UserSessionRepository repository, AppProperties properties, Clock clock) {
        this.repository = repository;
        this.refreshTtl = properties.security().refreshTokenTtl();
        this.clock = clock;
    }

    /** Результат створення сесії: сама сесія та «сирий» refresh-токен для cookie. */
    public record CreatedSession(UserSession session, String refreshToken) {
    }

    @Transactional
    public CreatedSession create(User user, String userAgent, String ipAddress) {
        String refreshToken = Tokens.randomToken(32);
        Instant now = clock.instant();
        UserSession session = new UserSession(user, Tokens.sha256(refreshToken), truncate(userAgent, 300),
                truncate(ipAddress, 64), now, now.plus(refreshTtl));
        repository.save(session);
        return new CreatedSession(session, refreshToken);
    }

    /** Знаходить активну сесію за refresh-токеном та оновлює час останнього використання. */
    @Transactional
    public UserSession useRefreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw ApiException.unauthorized("NO_SESSION", "Сесію не знайдено. Увійдіть знову.");
        }
        UserSession session = repository.findByRefreshTokenHash(Tokens.sha256(refreshToken))
                .filter(s -> s.isActive(clock.instant()))
                .orElseThrow(() -> ApiException.unauthorized("SESSION_EXPIRED", "Сесія завершена. Увійдіть знову."));
        if (session.getUser().isBlocked()) {
            throw ApiException.forbidden("ACCOUNT_BLOCKED", "Обліковий запис заблоковано адміністратором");
        }
        session.setLastUsedAt(clock.instant());
        return session;
    }

    /** Активна сесія з користувачем (для перевірки access-токена на кожному запиті). */
    @Transactional(readOnly = true)
    public Optional<UserSession> findActive(UUID sessionId) {
        Instant now = clock.instant();
        return repository.findWithUser(sessionId).filter(s -> s.isActive(now));
    }

    @Transactional(readOnly = true)
    public List<UserSession> listActive(Long userId) {
        return repository.findActiveByUser(userId, clock.instant());
    }

    @Transactional
    public void revoke(UUID sessionId) {
        repository.findById(sessionId).ifPresent(s -> {
            if (s.getRevokedAt() == null) {
                s.setRevokedAt(clock.instant());
            }
        });
    }

    @Transactional
    public void revokeOwned(Long userId, UUID sessionId) {
        UserSession session = repository.findWithUser(sessionId)
                .filter(s -> s.getUser().getId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Сесію не знайдено"));
        if (session.getRevokedAt() == null) {
            session.setRevokedAt(clock.instant());
        }
    }

    /** Завершує усі сесії користувача, крім зазначеної (null — завершити всі). */
    @Transactional
    public int revokeAll(Long userId, UUID exceptSessionId) {
        return repository.revokeAllForUser(userId, exceptSessionId, clock.instant());
    }

    /** Щоденне очищення прострочених та відкликаних сесій. */
    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void cleanup() {
        repository.deleteStale(clock.instant().minus(Duration.ofDays(30)));
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}

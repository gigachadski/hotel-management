package hotel.auth;

import com.nimbusds.jwt.JWTClaimsSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.auth.AuthDtos.AuthResponse;
import hotel.auth.AuthDtos.LoginRequest;
import hotel.auth.AuthDtos.MfaRequest;
import hotel.auth.AuthDtos.RegisterRequest;
import hotel.common.ApiException;
import hotel.common.Tokens;
import hotel.common.ValidationRules;
import hotel.config.AppProperties;
import hotel.notification.NotificationService;
import hotel.user.Role;
import hotel.user.User;
import hotel.user.UserDto;
import hotel.user.UserRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalLong;

/**
 * Бізнес-логіка автентифікації: реєстрація, вхід (з 2FA для адміністраторів), оновлення токена,
 * вихід, відновлення пароля, тимчасове блокування після невдалих спроб входу.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessions;
    private final JwtService jwt;
    private final TotpService totp;
    private final PasswordResetTokenRepository resetTokens;
    private final NotificationService notifications;
    private final AppProperties properties;
    private final Clock clock;
    /** Хеш-«пустушка» для вирівнювання часу відповіді, якщо користувача не знайдено. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, SessionService sessions, JwtService jwt,
                       TotpService totp, PasswordResetTokenRepository resetTokens, NotificationService notifications,
                       AppProperties properties, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.sessions = sessions;
        this.jwt = jwt;
        this.totp = totp;
        this.resetTokens = resetTokens;
        this.notifications = notifications;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(Tokens.randomToken(16));
    }

    /** Інформація про клієнта для журналу сесій. */
    public record ClientInfo(String userAgent, String ipAddress) {
    }

    /** Результат автентифікації: відповідь клієнту та refresh-токен для HttpOnly cookie (може бути null). */
    public record AuthResult(AuthResponse response, String refreshToken) {
    }

    @Transactional
    public AuthResult register(RegisterRequest request, ClientInfo client) {
        String email = ValidationRules.normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("EMAIL_TAKEN", "Користувач з такою електронною поштою вже існує");
        }
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPhone(ValidationRules.normalizePhone(request.phone()));
        user.setRole(Role.GUEST);
        users.save(user);
        log.info("Зареєстровано нового гостя id={}", user.getId());
        return issueSession(user, client);
    }

    /**
     * Перший крок входу: перевірка логіна і пароля.
     * Метод навмисно не транзакційний, щоб лічильник невдалих спроб зберігався навіть у разі помилки.
     */
    public AuthResult login(LoginRequest request, ClientInfo client) {
        User user = users.findByEmail(ValidationRules.normalizeEmail(request.email())).orElse(null);
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyHash);
            throw invalidCredentials();
        }
        Instant now = clock.instant();
        if (user.isLocked(now)) {
            throw lockedError(user, now);
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            registerFailure(user);
            if (user.isLocked(clock.instant())) {
                throw lockedError(user, clock.instant());
            }
            throw invalidCredentials();
        }
        if (user.isBlocked()) {
            throw ApiException.forbidden("ACCOUNT_BLOCKED", "Обліковий запис заблоковано адміністратором"
                    + (user.getBlockedReason() != null ? ": " + user.getBlockedReason() : ""));
        }
        if (requiresMfa(user)) {
            String mfaToken = jwt.createMfaToken(user);
            if (!user.isTotpEnabled()) {
                if (user.getTotpSecret() == null) {
                    user.setTotpSecret(totp.generateSecret());
                    users.save(user);
                }
                String uri = totp.buildOtpAuthUri(properties.hotel().name(), user.getEmail(), user.getTotpSecret());
                return new AuthResult(AuthResponse.mfaSetup(mfaToken, user.getTotpSecret(), uri), null);
            }
            return new AuthResult(AuthResponse.mfaRequired(mfaToken), null);
        }
        resetFailures(user);
        return issueSession(user, client);
    }

    /** Другий крок входу: перевірка TOTP-коду (і завершення налаштування 2FA при першому вході). */
    public AuthResult verifyMfa(MfaRequest request, ClientInfo client) {
        JWTClaimsSet claims = jwt.verify(request.mfaToken(), JwtService.TYPE_MFA)
                .orElseThrow(() -> ApiException.unauthorized("MFA_TOKEN_INVALID",
                        "Час на введення коду минув. Увійдіть знову."));
        User user = users.findById(Long.valueOf(claims.getSubject()))
                .orElseThrow(() -> ApiException.unauthorized("MFA_TOKEN_INVALID", "Користувача не знайдено"));
        Instant now = clock.instant();
        if (user.isLocked(now)) {
            throw lockedError(user, now);
        }
        if (user.isBlocked()) {
            throw ApiException.forbidden("ACCOUNT_BLOCKED", "Обліковий запис заблоковано адміністратором");
        }
        OptionalLong step = totp.verify(user.getTotpSecret(), request.code(), user.getTotpLastStep());
        if (step.isEmpty()) {
            registerFailure(user);
            if (user.isLocked(clock.instant())) {
                throw lockedError(user, clock.instant());
            }
            throw ApiException.unauthorized("MFA_CODE_INVALID", "Невірний код підтвердження");
        }
        user.setTotpLastStep(step.getAsLong());
        if (!user.isTotpEnabled()) {
            user.setTotpEnabled(true);
            log.info("Двофакторну автентифікацію увімкнено для користувача id={}", user.getId());
        }
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        users.save(user);
        return issueSession(user, client);
    }

    /** Видає новий access-токен за refresh-токеном із HttpOnly cookie. */
    @Transactional
    public AuthResult refresh(String refreshToken) {
        UserSession session = sessions.useRefreshToken(refreshToken);
        User user = session.getUser();
        String accessToken = jwt.createAccessToken(user, session.getId());
        return new AuthResult(AuthResponse.authenticated(accessToken, jwt.accessTtl().toSeconds(), UserDto.from(user)),
                null);
    }

    @Transactional
    public void logout(AuthenticatedUser current, String refreshToken) {
        if (current != null) {
            sessions.revoke(current.sessionId());
            return;
        }
        if (refreshToken != null && !refreshToken.isBlank()) {
            try {
                sessions.revoke(sessions.useRefreshToken(refreshToken).getId());
            } catch (ApiException ignored) {
                // сесія вже неактивна
            }
        }
    }

    /**
     * Ініціює відновлення пароля: надсилає на пошту одноразове посилання.
     * Відповідь однакова незалежно від існування облікового запису (захист від перебору email).
     */
    @Transactional
    public void forgotPassword(String email) {
        users.findByEmail(ValidationRules.normalizeEmail(email))
                .filter(user -> !user.isBlocked())
                .ifPresent(user -> {
                    Instant now = clock.instant();
                    resetTokens.invalidateAllForUser(user.getId(), now);
                    String token = Tokens.randomToken(32);
                    Duration ttl = properties.security().passwordResetTtl();
                    resetTokens.save(new PasswordResetToken(user, Tokens.sha256(token), now, now.plus(ttl)));
                    String link = properties.publicUrl() + "/reset-password#token=" + token;
                    notifications.sendPasswordReset(user, link, ttl.toMinutes());
                    log.info("Запит на відновлення пароля для користувача id={}", user.getId());
                });
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        PasswordResetToken resetToken = resetTokens.findByHash(Tokens.sha256(token))
                .filter(t -> t.isUsable(clock.instant()))
                .orElseThrow(() -> ApiException.badRequest("RESET_TOKEN_INVALID",
                        "Посилання для відновлення пароля недійсне або застаріло. Надішліть запит повторно."));
        User user = resetToken.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        resetToken.setUsedAt(clock.instant());
        sessions.revokeAll(user.getId(), null);
        notifications.sendPasswordChanged(user);
        log.info("Пароль користувача id={} змінено через відновлення", user.getId());
    }

    private boolean requiresMfa(User user) {
        return user.getRole() == Role.ADMIN && (properties.security().adminMfaRequired() || user.isTotpEnabled());
    }

    private AuthResult issueSession(User user, ClientInfo client) {
        SessionService.CreatedSession created = sessions.create(user, client.userAgent(), client.ipAddress());
        String accessToken = jwt.createAccessToken(user, created.session().getId());
        AuthResponse response = AuthResponse.authenticated(accessToken, jwt.accessTtl().toSeconds(), UserDto.from(user));
        return new AuthResult(response, created.refreshToken());
    }

    private void registerFailure(User user) {
        int attempts = user.getFailedLoginAttempts() + 1;
        if (attempts >= properties.security().maxFailedLogins()) {
            user.setLockedUntil(clock.instant().plus(properties.security().lockoutDuration()));
            user.setFailedLoginAttempts(0);
            log.warn("Обліковий запис id={} тимчасово заблоковано після {} невдалих спроб входу", user.getId(), attempts);
        } else {
            user.setFailedLoginAttempts(attempts);
        }
        users.save(user);
    }

    private void resetFailures(User user) {
        if (user.getFailedLoginAttempts() > 0 || user.getLockedUntil() != null) {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            users.save(user);
        }
    }

    private static ApiException invalidCredentials() {
        return ApiException.unauthorized("INVALID_CREDENTIALS", "Невірний логін або пароль");
    }

    private static ApiException lockedError(User user, Instant now) {
        long minutes = Math.max(1, Duration.between(now, user.getLockedUntil()).toMinutes() + 1);
        return new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED",
                "Обліковий запис тимчасово заблоковано через численні невдалі спроби входу. Спробуйте через "
                        + minutes + " хв або скористайтеся відновленням пароля.");
    }
}

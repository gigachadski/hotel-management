package hotel.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.auth.SessionService;
import hotel.common.ApiException;
import hotel.common.PageResponse;
import hotel.common.ValidationRules;
import hotel.notification.NotificationService;
import hotel.user.UserDtos.AdminUpdateUserRequest;
import hotel.user.UserDtos.CreateUserRequest;
import hotel.user.UserDtos.ProfileUpdateRequest;
import hotel.user.UserDtos.SessionDto;

import java.util.List;
import java.util.UUID;

/**
 * Керування обліковими записами: профіль користувача, створення персоналу,
 * зміна ролей (надання / відкликання прав), блокування користувачів.
 */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessions;
    private final NotificationService notifications;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder, SessionService sessions,
                       NotificationService notifications) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.sessions = sessions;
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public User get(Long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("Користувача не знайдено"));
    }

    @Transactional(readOnly = true)
    public UserDto getDto(Long id) {
        return UserDto.from(get(id));
    }

    // ---------- Профіль ----------

    @Transactional
    public UserDto updateProfile(Long userId, ProfileUpdateRequest request) {
        User user = get(userId);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPhone(ValidationRules.normalizePhone(request.phone()));
        return UserDto.from(user);
    }

    /** Зміна пароля з підтвердженням поточного; інші сесії користувача завершуються. */
    @Transactional
    public void changePassword(Long userId, UUID currentSessionId, String currentPassword, String newPassword) {
        User user = get(userId);
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Поточний пароль введено невірно");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw ApiException.badRequest("SAME_PASSWORD", "Новий пароль має відрізнятися від поточного");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        sessions.revokeAll(userId, currentSessionId);
        notifications.sendPasswordChanged(user);
    }

    @Transactional(readOnly = true)
    public List<SessionDto> sessions(Long userId, UUID currentSessionId) {
        return sessions.listActive(userId).stream()
                .map(s -> new SessionDto(s.getId(), s.getUserAgent(), s.getIpAddress(), s.getCreatedAt(),
                        s.getLastUsedAt(), s.getId().equals(currentSessionId)))
                .toList();
    }

    // ---------- Адміністрування ----------

    @Transactional(readOnly = true)
    public PageResponse<UserDto> search(String search, Role role, Boolean blocked, int page, int size) {
        String term = search == null ? "" : search.trim().toLowerCase();
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(users.search(term, role, blocked, pageable), UserDto::from);
    }

    @Transactional
    public UserDto create(CreateUserRequest request) {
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
        user.setRole(request.role());
        users.save(user);
        log.info("Адміністратор створив обліковий запис id={} з роллю {}", user.getId(), user.getRole());
        return UserDto.from(user);
    }

    @Transactional
    public UserDto update(Long id, AdminUpdateUserRequest request) {
        User user = get(id);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPhone(ValidationRules.normalizePhone(request.phone()));
        return UserDto.from(user);
    }

    /** Надання, зміна або відкликання прав доступу (зміна ролі). Активні сесії користувача завершуються. */
    @Transactional
    public UserDto changeRole(Long actorId, Long id, Role role) {
        User user = get(id);
        if (user.getId().equals(actorId)) {
            throw ApiException.rule("SELF_ROLE_CHANGE", "Не можна змінити роль власного облікового запису");
        }
        if (user.getRole() == Role.ADMIN && role != Role.ADMIN) {
            ensureAnotherAdminExists();
        }
        if (user.getRole() != role) {
            log.info("Роль користувача id={} змінено: {} -> {} (адміністратор id={})", id, user.getRole(), role, actorId);
            user.setRole(role);
            if (role != Role.ADMIN) {
                user.setTotpEnabled(false);
                user.setTotpSecret(null);
                user.setTotpLastStep(null);
            }
            sessions.revokeAll(id, null);
        }
        return UserDto.from(user);
    }

    @Transactional
    public UserDto block(Long actorId, Long id, String reason) {
        User user = get(id);
        if (user.getId().equals(actorId)) {
            throw ApiException.rule("SELF_BLOCK", "Не можна заблокувати власний обліковий запис");
        }
        if (user.getRole() == Role.ADMIN && !user.isBlocked()) {
            ensureAnotherAdminExists();
        }
        user.setBlocked(true);
        user.setBlockedReason(reason == null || reason.isBlank() ? null : reason.trim());
        sessions.revokeAll(id, null);
        log.info("Користувача id={} заблоковано адміністратором id={}", id, actorId);
        return UserDto.from(user);
    }

    @Transactional
    public UserDto unblock(Long id) {
        User user = get(id);
        user.setBlocked(false);
        user.setBlockedReason(null);
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        return UserDto.from(user);
    }

    /** Скидання 2FA (наприклад, якщо адміністратор втратив телефон). */
    @Transactional
    public UserDto resetMfa(Long id) {
        User user = get(id);
        user.setTotpEnabled(false);
        user.setTotpSecret(null);
        user.setTotpLastStep(null);
        sessions.revokeAll(id, null);
        return UserDto.from(user);
    }

    @Transactional
    public int revokeSessions(Long id) {
        get(id);
        return sessions.revokeAll(id, null);
    }

    private void ensureAnotherAdminExists() {
        if (users.countByRoleAndBlockedFalse(Role.ADMIN) <= 1) {
            throw ApiException.rule("LAST_ADMIN", "У системі має залишатися щонайменше один активний адміністратор");
        }
    }
}

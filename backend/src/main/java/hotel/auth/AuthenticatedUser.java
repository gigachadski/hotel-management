package hotel.auth;

import hotel.user.Role;

import java.util.UUID;

/**
 * Принципал автентифікованого користувача, доступний у контролерах через {@code @AuthenticationPrincipal}.
 *
 * @param id        ідентифікатор користувача
 * @param email     електронна пошта
 * @param fullName  ім'я та прізвище
 * @param role      роль
 * @param sessionId ідентифікатор поточної сесії (пристрою)
 */
public record AuthenticatedUser(Long id, String email, String fullName, Role role, UUID sessionId) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}

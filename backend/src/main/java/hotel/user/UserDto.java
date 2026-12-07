package hotel.user;

import java.time.Instant;

/**
 * Представлення користувача для клієнта (без хешу пароля та секретів 2FA).
 */
public record UserDto(Long id, String email, String firstName, String lastName, String fullName, String phone,
                      Role role, boolean blocked, String blockedReason, boolean mfaEnabled, Instant createdAt) {

    public static UserDto from(User user) {
        return new UserDto(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                user.getFullName(), user.getPhone(), user.getRole(), user.isBlocked(), user.getBlockedReason(),
                user.isTotpEnabled(), user.getCreatedAt());
    }
}

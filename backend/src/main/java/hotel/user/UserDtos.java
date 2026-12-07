package hotel.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import hotel.common.ValidationRules;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO профілю користувача та адміністрування облікових записів.
 */
public final class UserDtos {

    private UserDtos() {
    }

    /** Редагування інформації про себе (ТЗ 4.1.2.3.1). */
    public record ProfileUpdateRequest(
            @NotBlank(message = "Вкажіть ім'я")
            @Size(max = 100)
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String firstName,
            @NotBlank(message = "Вкажіть прізвище")
            @Size(max = 100)
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String lastName,
            @NotBlank(message = "Вкажіть номер телефону")
            @Pattern(regexp = ValidationRules.PHONE, message = ValidationRules.PHONE_MESSAGE)
            String phone) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Вкажіть поточний пароль") String currentPassword,
            @NotBlank(message = "Вкажіть новий пароль")
            @Pattern(regexp = ValidationRules.PASSWORD, message = ValidationRules.PASSWORD_MESSAGE)
            String newPassword) {
    }

    /** Створення облікового запису адміністратором (зокрема для персоналу). */
    public record CreateUserRequest(
            @NotBlank(message = "Вкажіть електронну пошту")
            @Size(max = 255)
            @Pattern(regexp = ValidationRules.EMAIL, message = ValidationRules.EMAIL_MESSAGE)
            String email,
            @NotBlank(message = "Вкажіть пароль")
            @Pattern(regexp = ValidationRules.PASSWORD, message = ValidationRules.PASSWORD_MESSAGE)
            String password,
            @NotBlank(message = "Вкажіть ім'я")
            @Size(max = 100)
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String firstName,
            @NotBlank(message = "Вкажіть прізвище")
            @Size(max = 100)
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String lastName,
            @Pattern(regexp = ValidationRules.PHONE, message = ValidationRules.PHONE_MESSAGE)
            String phone,
            @NotNull(message = "Оберіть роль")
            Role role) {
    }

    public record AdminUpdateUserRequest(
            @NotBlank(message = "Вкажіть ім'я")
            @Size(max = 100)
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String firstName,
            @NotBlank(message = "Вкажіть прізвище")
            @Size(max = 100)
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String lastName,
            @Pattern(regexp = ValidationRules.PHONE, message = ValidationRules.PHONE_MESSAGE)
            String phone) {
    }

    public record ChangeRoleRequest(@NotNull(message = "Оберіть роль") Role role) {
    }

    public record BlockRequest(@Size(max = 500, message = "Причина задовга") String reason) {
    }

    public record SessionDto(UUID id, String userAgent, String ipAddress, Instant createdAt, Instant lastUsedAt,
                             boolean current) {
    }
}

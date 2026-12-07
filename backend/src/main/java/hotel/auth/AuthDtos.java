package hotel.auth;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import hotel.common.ValidationRules;
import hotel.user.UserDto;

/**
 * Об'єкти передачі даних модуля автентифікації.
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    /** Реєстрація нового гостя (ТЗ 4.1.2.1). */
    public record RegisterRequest(
            @NotBlank(message = "Вкажіть електронну пошту")
            @Size(max = 255, message = "Електронна пошта задовга")
            @Pattern(regexp = ValidationRules.EMAIL, message = ValidationRules.EMAIL_MESSAGE)
            String email,

            @NotBlank(message = "Вкажіть пароль")
            @Pattern(regexp = ValidationRules.PASSWORD, message = ValidationRules.PASSWORD_MESSAGE)
            String password,

            @NotBlank(message = "Вкажіть ім'я")
            @Size(max = 100, message = "Ім'я задовге")
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String firstName,

            @NotBlank(message = "Вкажіть прізвище")
            @Size(max = 100, message = "Прізвище задовге")
            @Pattern(regexp = ValidationRules.PERSON_NAME, message = ValidationRules.PERSON_NAME_MESSAGE)
            String lastName,

            @NotBlank(message = "Вкажіть номер телефону")
            @Pattern(regexp = ValidationRules.PHONE, message = ValidationRules.PHONE_MESSAGE)
            String phone,

            @AssertTrue(message = "Необхідно погодитися з умовами надання послуг")
            boolean acceptTerms) {
    }

    public record LoginRequest(
            @NotBlank(message = "Вкажіть електронну пошту") String email,
            @NotBlank(message = "Вкажіть пароль") String password) {
    }

    /** Другий крок входу адміністратора: код із застосунку-автентифікатора. */
    public record MfaRequest(
            @NotBlank String mfaToken,
            @NotBlank(message = "Вкажіть код")
            @Pattern(regexp = "\\d{6}", message = "Код має складатися з 6 цифр")
            String code) {
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Вкажіть електронну пошту")
            @Pattern(regexp = ValidationRules.EMAIL, message = ValidationRules.EMAIL_MESSAGE)
            String email) {
    }

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank(message = "Вкажіть новий пароль")
            @Pattern(regexp = ValidationRules.PASSWORD, message = ValidationRules.PASSWORD_MESSAGE)
            String newPassword) {
    }

    /** Статус процедури входу. */
    public enum AuthStatus {
        /** Вхід виконано, видано токен доступу. */
        AUTHENTICATED,
        /** Потрібен код двофакторної автентифікації. */
        MFA_REQUIRED,
        /** Потрібно налаштувати двофакторну автентифікацію (перший вхід адміністратора). */
        MFA_SETUP_REQUIRED
    }

    public record AuthResponse(AuthStatus status, String accessToken, Long expiresIn, UserDto user,
                               String mfaToken, String totpSecret, String otpauthUri) {

        public static AuthResponse authenticated(String accessToken, long expiresIn, UserDto user) {
            return new AuthResponse(AuthStatus.AUTHENTICATED, accessToken, expiresIn, user, null, null, null);
        }

        public static AuthResponse mfaRequired(String mfaToken) {
            return new AuthResponse(AuthStatus.MFA_REQUIRED, null, null, null, mfaToken, null, null);
        }

        public static AuthResponse mfaSetup(String mfaToken, String secret, String uri) {
            return new AuthResponse(AuthStatus.MFA_SETUP_REQUIRED, null, null, null, mfaToken, secret, uri);
        }
    }

    public record MessageResponse(String message) {
    }
}

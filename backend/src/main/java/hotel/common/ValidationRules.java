package hotel.common;

/**
 * Регулярні вирази та повідомлення для валідації вхідних даних.
 * Ті самі правила продубльовано на клієнті (frontend/src/lib/validation.ts).
 */
public final class ValidationRules {

    /** Формат електронної пошти (ТЗ 4.1.2.1.1.1). */
    public static final String EMAIL = "^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$";
    public static final String EMAIL_MESSAGE = "Некоректний формат електронної пошти";

    /**
     * Пароль (ТЗ 4.1.2.1.3): 8–24 символи, щонайменше одна літера, одна цифра та один спеціальний символ.
     * Пробіли не допускаються.
     */
    public static final String PASSWORD = "^(?=.*\\p{L})(?=.*\\p{Nd})(?=.*[^\\p{L}\\p{Nd}\\s])\\S{8,24}$";
    public static final String PASSWORD_MESSAGE =
            "Пароль має містити від 8 до 24 символів, щонайменше одну літеру, одну цифру та один спеціальний символ (без пробілів)";

    /** Телефон у міжнародному форматі: необов'язковий «+» та 10–15 цифр. */
    public static final String PHONE = "^\\+?[0-9]{10,15}$";
    public static final String PHONE_MESSAGE = "Номер телефону має містити 10–15 цифр, наприклад +380501234567";

    /** Ім'я / прізвище: літери, пробіл, апостроф, дефіс. */
    public static final String PERSON_NAME = "^\\p{L}[\\p{L} '’`-]{0,99}$";
    public static final String PERSON_NAME_MESSAGE = "Допустимі лише літери, пробіл, апостроф та дефіс";

    private ValidationRules() {
    }

    /** Нормалізує номер телефону: видаляє пробіли, дужки та дефіси. */
    public static String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String normalized = phone.replaceAll("[\\s()\\-]", "");
        return normalized.isEmpty() ? null : normalized;
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }
}

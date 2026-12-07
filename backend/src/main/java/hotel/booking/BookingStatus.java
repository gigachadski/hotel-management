package hotel.booking;

import java.util.EnumSet;
import java.util.Set;

/**
 * Життєвий цикл бронювання.
 */
public enum BookingStatus {
    /** Створено, очікує оплати / підтвердження. */
    PENDING,
    /** Підтверджено (оплачено онлайн або підтверджено адміністратором). */
    CONFIRMED,
    /** Гість заїхав (поселення виконано). */
    CHECKED_IN,
    /** Гість виїхав. */
    CHECKED_OUT,
    /** Скасовано. */
    CANCELLED;

    /** Статуси, що займають номер на період проживання (беруть участь у перевірці перетину дат). */
    public static final Set<BookingStatus> ACTIVE = EnumSet.of(PENDING, CONFIRMED, CHECKED_IN);

    public boolean isActive() {
        return ACTIVE.contains(this);
    }
}

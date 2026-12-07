package hotel.common;

import java.time.Instant;
import java.util.Map;

/**
 * Уніфікований формат відповіді з помилкою для всіх ендпоінтів REST API.
 *
 * @param status      HTTP-статус
 * @param code        машинозчитуваний код помилки
 * @param message     повідомлення для користувача
 * @param fieldErrors помилки валідації окремих полів (назва поля → повідомлення)
 * @param requestId   ідентифікатор запиту для пошуку в журналах
 * @param timestamp   час виникнення помилки
 */
public record ApiError(int status, String code, String message, Map<String, String> fieldErrors,
                       String requestId, Instant timestamp) {
}

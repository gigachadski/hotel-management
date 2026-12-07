package hotel.booking;

import org.springframework.stereotype.Component;
import hotel.auth.AuthenticatedUser;

import java.time.Clock;

/**
 * Запис подій у детальну історію бронювання.
 */
@Component
public class BookingEventLogger {

    public static final String SYSTEM_ACTOR = "Система";

    private final BookingEventRepository repository;
    private final Clock clock;

    public BookingEventLogger(BookingEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public void log(Booking booking, String type, String message, AuthenticatedUser actor) {
        repository.save(new BookingEvent(booking.getId(), type, message,
                actor == null ? null : actor.id(),
                actor == null ? SYSTEM_ACTOR : actor.fullName(),
                clock.instant()));
    }
}

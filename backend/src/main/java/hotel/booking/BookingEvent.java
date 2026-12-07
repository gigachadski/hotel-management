package hotel.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Подія в історії бронювання (створення, оплата, зміна дат, заселення тощо).
 */
@Entity
@Table(name = "booking_events")
public class BookingEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(nullable = false)
    private String type;

    @Column(nullable = false)
    private String message;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "actor_name")
    private String actorName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected BookingEvent() {
    }

    public BookingEvent(Long bookingId, String type, String message, Long actorId, String actorName, Instant createdAt) {
        this.bookingId = bookingId;
        this.type = type;
        this.message = message.length() > 500 ? message.substring(0, 500) : message;
        this.actorId = actorId;
        this.actorName = actorName;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public String getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public String getActorName() {
        return actorName;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

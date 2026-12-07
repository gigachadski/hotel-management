package hotel.housekeeping;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import hotel.room.CleaningType;
import hotel.room.HousekeepingStatus;

import java.time.Instant;

/**
 * Запис журналу зміни стану номера (хто, коли і на який статус змінив).
 */
@Entity
@Table(name = "housekeeping_log")
public class HousekeepingLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status")
    private HousekeepingStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false)
    private HousekeepingStatus toStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "cleaning_type")
    private CleaningType cleaningType;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "actor_name")
    private String actorName;

    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected HousekeepingLog() {
    }

    public HousekeepingLog(Long roomId, HousekeepingStatus fromStatus, HousekeepingStatus toStatus,
                           CleaningType cleaningType, Long actorId, String actorName, String note, Instant createdAt) {
        this.roomId = roomId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.cleaningType = cleaningType;
        this.actorId = actorId;
        this.actorName = actorName;
        this.note = note;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Long getRoomId() {
        return roomId;
    }

    public HousekeepingStatus getFromStatus() {
        return fromStatus;
    }

    public HousekeepingStatus getToStatus() {
        return toStatus;
    }

    public CleaningType getCleaningType() {
        return cleaningType;
    }

    public String getActorName() {
        return actorName;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

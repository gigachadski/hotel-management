package hotel.housekeeping;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.auth.AuthenticatedUser;
import hotel.booking.Booking;
import hotel.booking.BookingRepository;
import hotel.common.ApiException;
import hotel.config.AppProperties;
import hotel.room.CleaningType;
import hotel.room.HousekeepingStatus;
import hotel.room.Room;
import hotel.room.RoomRepository;
import hotel.user.UserRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Господарська служба: список завдань на прибирання (UC-09, FR-13), зміна статусів номерів (UC-10, FR-14),
 * перевірка якості прибирання адміністратором та щоденне планування поточного прибирання.
 */
@Service
public class HousekeepingService {

    private static final Logger log = LoggerFactory.getLogger(HousekeepingService.class);

    private final RoomRepository rooms;
    private final BookingRepository bookings;
    private final UserRepository users;
    private final HousekeepingLogRepository logs;
    private final AppProperties properties;
    private final Clock clock;

    public HousekeepingService(RoomRepository rooms, BookingRepository bookings, UserRepository users,
                               HousekeepingLogRepository logs, AppProperties properties, Clock clock) {
        this.rooms = rooms;
        this.bookings = bookings;
        this.users = users;
        this.logs = logs;
        this.properties = properties;
        this.clock = clock;
    }

    /** Завдання для покоївки. */
    public record TaskDto(Long roomId, String number, String name, String categoryName, int floor,
                          HousekeepingStatus status, CleaningType cleaningType, boolean occupied,
                          boolean arrivalToday, String guestName, String assigneeName, Long assigneeId,
                          Instant updatedAt) {
    }

    public record TaskListDto(LocalDate date, List<TaskDto> tasks, long dirty, long inProgress, long inspection,
                              long clean, boolean inspectionRequired) {
    }

    public record LogDto(Long roomId, HousekeepingStatus fromStatus, HousekeepingStatus toStatus,
                         CleaningType cleaningType, String actorName, String note, Instant createdAt) {
        static LogDto from(HousekeepingLog l) {
            return new LogDto(l.getRoomId(), l.getFromStatus(), l.getToStatus(), l.getCleaningType(),
                    l.getActorName(), l.getNote(), l.getCreatedAt());
        }
    }

    /**
     * Формує список номерів, що потребують прибирання, з пріоритетом: спочатку номери,
     * у які сьогодні очікується заїзд, потім звільнені після виїзду, потім поточне прибирання.
     */
    @Transactional(readOnly = true)
    public TaskListDto tasks() {
        LocalDate today = LocalDate.now(clock);
        Set<HousekeepingStatus> taskStatuses = EnumSet.of(HousekeepingStatus.DIRTY, HousekeepingStatus.IN_PROGRESS,
                HousekeepingStatus.INSPECTION);
        List<Room> taskRooms = rooms.findActiveByStatuses(taskStatuses);
        Map<Long, Booking> inHouse = bookings.findInHouse().stream()
                .collect(Collectors.toMap(b -> b.getRoom().getId(), Function.identity(), (a, b) -> a));
        Set<Long> arrivals = taskRooms.isEmpty() ? Set.of()
                : bookings.findArrivalsForRooms(taskRooms.stream().map(Room::getId).toList(), today).stream()
                .map(b -> b.getRoom().getId()).collect(Collectors.toSet());

        List<TaskDto> tasks = taskRooms.stream()
                .map(r -> {
                    Booking stay = inHouse.get(r.getId());
                    return new TaskDto(r.getId(), r.getNumber(), r.getName(), r.getCategory().getName(), r.getFloor(),
                            r.getHousekeepingStatus(), r.getCleaningType(), stay != null, arrivals.contains(r.getId()),
                            stay == null ? null : stay.getGuestFullName(),
                            r.getHousekeepingAssignee() == null ? null : r.getHousekeepingAssignee().getFullName(),
                            r.getHousekeepingAssignee() == null ? null : r.getHousekeepingAssignee().getId(),
                            r.getHousekeepingUpdatedAt());
                })
                .sorted(Comparator.comparingInt(HousekeepingService::priority)
                        .thenComparing(TaskDto::floor)
                        .thenComparing(TaskDto::number))
                .toList();

        return new TaskListDto(today, tasks,
                rooms.countByActiveTrueAndHousekeepingStatus(HousekeepingStatus.DIRTY),
                rooms.countByActiveTrueAndHousekeepingStatus(HousekeepingStatus.IN_PROGRESS),
                rooms.countByActiveTrueAndHousekeepingStatus(HousekeepingStatus.INSPECTION),
                rooms.countByActiveTrueAndHousekeepingStatus(HousekeepingStatus.CLEAN),
                properties.housekeeping().inspectionRequired());
    }

    private static int priority(TaskDto t) {
        if (t.status() == HousekeepingStatus.INSPECTION) {
            return 5;
        }
        if (t.arrivalToday()) {
            return 0;
        }
        if (t.status() == HousekeepingStatus.IN_PROGRESS) {
            return 1;
        }
        return t.occupied() ? 3 : 2;
    }

    /** Покоївка розпочинає прибирання номера. */
    @Transactional
    public void start(AuthenticatedUser me, Long roomId) {
        Room room = find(roomId);
        if (room.getHousekeepingStatus() != HousekeepingStatus.DIRTY
                && room.getHousekeepingStatus() != HousekeepingStatus.IN_PROGRESS) {
            throw ApiException.rule("INVALID_ROOM_STATUS", "Розпочати прибирання можна лише для номера зі статусом «Брудний»");
        }
        room.setHousekeepingAssignee(users.getReferenceById(me.id()));
        changeStatus(room, HousekeepingStatus.IN_PROGRESS, room.getCleaningType(), me, "Розпочато прибирання");
    }

    /**
     * Покоївка відмічає номер як прибраний. Якщо перевірка не вимагається, номер одразу стає «Чистим»
     * і доступним для поселення; інакше — переходить у статус «На перевірці».
     */
    @Transactional
    public void complete(AuthenticatedUser me, Long roomId) {
        Room room = find(roomId);
        if (room.getHousekeepingStatus() != HousekeepingStatus.DIRTY
                && room.getHousekeepingStatus() != HousekeepingStatus.IN_PROGRESS) {
            throw ApiException.rule("INVALID_ROOM_STATUS", "Номер не потребує прибирання");
        }
        HousekeepingStatus target = properties.housekeeping().inspectionRequired()
                ? HousekeepingStatus.INSPECTION : HousekeepingStatus.CLEAN;
        room.setHousekeepingAssignee(users.getReferenceById(me.id()));
        changeStatus(room, target, room.getCleaningType(), me, "Прибирання завершено");
    }

    /** Перевірка якості прибирання адміністратором. */
    @Transactional
    public void inspect(AuthenticatedUser me, Long roomId, boolean approved, String note) {
        Room room = find(roomId);
        if (room.getHousekeepingStatus() != HousekeepingStatus.INSPECTION) {
            throw ApiException.rule("INVALID_ROOM_STATUS", "Номер не очікує перевірки");
        }
        if (approved) {
            changeStatus(room, HousekeepingStatus.CLEAN, room.getCleaningType(), me,
                    note == null || note.isBlank() ? "Перевірку пройдено" : note);
        } else {
            room.setHousekeepingAssignee(null);
            changeStatus(room, HousekeepingStatus.DIRTY, room.getCleaningType(), me,
                    note == null || note.isBlank() ? "Повторне прибирання: якість незадовільна" : note);
        }
    }

    /** Ручна зміна статусу номера адміністратором. */
    @Transactional
    public void setStatus(AuthenticatedUser me, Long roomId, HousekeepingStatus status, String note) {
        Room room = find(roomId);
        CleaningType type = room.getCleaningType();
        if (status == HousekeepingStatus.DIRTY && room.getHousekeepingStatus() != HousekeepingStatus.DIRTY) {
            type = bookings.findInHouse().stream().anyMatch(b -> b.getRoom().getId().equals(roomId))
                    ? CleaningType.STAYOVER : CleaningType.DEPARTURE;
            room.setHousekeepingAssignee(null);
        }
        changeStatus(room, status, type, me, note);
    }

    /** Зміна статусу з записом у журнал (використовується також під час виселення гостя). */
    public void changeStatus(Room room, HousekeepingStatus status, CleaningType type, AuthenticatedUser actor,
                             String note) {
        HousekeepingStatus from = room.getHousekeepingStatus();
        room.setHousekeepingStatus(status);
        room.setCleaningType(status == HousekeepingStatus.CLEAN || status == HousekeepingStatus.OUT_OF_ORDER ? null : type);
        if (status == HousekeepingStatus.CLEAN || status == HousekeepingStatus.OUT_OF_ORDER) {
            room.setHousekeepingAssignee(null);
        }
        room.setHousekeepingUpdatedAt(clock.instant());
        logs.save(new HousekeepingLog(room.getId(), from, status, type,
                actor == null ? null : actor.id(), actor == null ? "Система" : actor.fullName(), note, clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<LogDto> history(Long roomId, int limit) {
        PageRequest page = PageRequest.of(0, Math.min(Math.max(limit, 1), 200));
        return (roomId == null ? logs.findRecent(page) : logs.findRecentByRoom(roomId, page))
                .stream().map(LogDto::from).toList();
    }

    /**
     * Щоранку номери, у яких проживають гості, позначаються для поточного прибирання
     * (крім тих, з яких сьогодні виїзд — їх буде прибрано після виселення).
     */
    @Scheduled(cron = "${app.housekeeping.stayover-cron}", zone = "${app.hotel.timezone}")
    @Transactional
    public void scheduleStayoverCleaning() {
        LocalDate today = LocalDate.now(clock);
        int count = 0;
        for (Booking stay : bookings.findInHouse()) {
            Room room = stay.getRoom();
            if (room.getHousekeepingStatus() == HousekeepingStatus.CLEAN && stay.getCheckOut().isAfter(today)) {
                changeStatus(room, HousekeepingStatus.DIRTY, CleaningType.STAYOVER, null, "Щоденне поточне прибирання");
                count++;
            }
        }
        log.info("Заплановано поточне прибирання для {} номерів", count);
    }

    private Room find(Long roomId) {
        return rooms.findById(roomId).orElseThrow(() -> ApiException.notFound("Номер не знайдено"));
    }
}

package hotel.booking;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long>, JpaSpecificationExecutor<Booking> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    Optional<Booking> findByCode(String code);

    boolean existsByCode(String code);

    boolean existsByRoomId(Long roomId);

    /**
     * Перевірка перетину часових інтервалів: інтервали [a1, a2) та [b1, b2) перетинаються,
     * якщо a1 &lt; b2 та b1 &lt; a2. Дата виїзду не займає номер (у цей день можливий новий заїзд).
     */
    @Query("""
            select count(b) > 0 from Booking b
            where b.room.id = :roomId
              and b.status in :statuses
              and b.checkIn < :checkOut and b.checkOut > :checkIn
              and (:excludeId is null or b.id <> :excludeId)
            """)
    boolean existsOverlap(@Param("roomId") Long roomId, @Param("checkIn") LocalDate checkIn,
                          @Param("checkOut") LocalDate checkOut, @Param("excludeId") Long excludeId,
                          @Param("statuses") Collection<BookingStatus> statuses);

    @Query("select b from Booking b join fetch b.room r join fetch r.category where b.guest.id = :guestId order by b.createdAt desc")
    List<Booking> findByGuest(@Param("guestId") Long guestId);

    /** Бронювання, що потрапляють у видимий діапазон «Шахматки». */
    @Query("""
            select b from Booking b join fetch b.room
            where b.status <> hotel.booking.BookingStatus.CANCELLED
              and b.checkIn < :to and b.checkOut > :from
            order by b.checkIn
            """)
    List<Booking> findForPeriod(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("""
            select b from Booking b join fetch b.room
            where b.status in (hotel.booking.BookingStatus.PENDING, hotel.booking.BookingStatus.CONFIRMED)
              and b.checkIn <= :date
            order by b.checkIn, b.guestLastName
            """)
    List<Booking> findArrivalsUpTo(@Param("date") LocalDate date);

    @Query("""
            select b from Booking b join fetch b.room
            where b.status = hotel.booking.BookingStatus.CHECKED_IN and b.checkOut <= :date
            order by b.checkOut, b.guestLastName
            """)
    List<Booking> findDeparturesUpTo(@Param("date") LocalDate date);

    @Query("select b from Booking b join fetch b.room where b.status = hotel.booking.BookingStatus.CHECKED_IN")
    List<Booking> findInHouse();

    @Query("""
            select b from Booking b
            where b.status = hotel.booking.BookingStatus.PENDING
              and b.source = hotel.booking.BookingSource.ONLINE
              and b.holdExpiresAt is not null and b.holdExpiresAt < :now
              and b.paidAmount = 0
            """)
    List<Booking> findExpiredHolds(@Param("now") Instant now);

    @Query("select b from Booking b join fetch b.room where b.refundRequested = true order by b.cancelledAt desc")
    List<Booking> findRefundRequested();

    long countByRefundRequestedTrue();

    @Query("select count(b) from Booking b where b.status = hotel.booking.BookingStatus.PENDING")
    long countPending();

    /** Майбутні або поточні активні бронювання номера (перешкоджають видаленню номера). */
    @Query("""
            select count(b) from Booking b
            where b.room.id = :roomId and b.status in :statuses and b.checkOut > :today
            """)
    long countActiveForRoom(@Param("roomId") Long roomId, @Param("today") LocalDate today,
                            @Param("statuses") Collection<BookingStatus> statuses);

    /** Найближчий запланований заїзд у номер (для пріоритизації прибирання). */
    @Query("""
            select b from Booking b
            where b.room.id in :roomIds
              and b.status in (hotel.booking.BookingStatus.PENDING, hotel.booking.BookingStatus.CONFIRMED)
              and b.checkIn = :date
            """)
    List<Booking> findArrivalsForRooms(@Param("roomIds") Collection<Long> roomIds, @Param("date") LocalDate date);
}

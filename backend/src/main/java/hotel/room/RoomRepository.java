package hotel.room;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RoomRepository extends JpaRepository<Room, Long>, JpaSpecificationExecutor<Room> {

    /**
     * Блокування рядка номера (SELECT ... FOR UPDATE) на час транзакції бронювання.
     * Серіалізує паралельні спроби забронювати один і той самий номер.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Room r where r.id = :id")
    Optional<Room> findByIdForUpdate(@Param("id") Long id);

    @Query("select count(r) > 0 from Room r where lower(r.number) = lower(:number) and (:excludeId is null or r.id <> :excludeId)")
    boolean existsByNumber(@Param("number") String number, @Param("excludeId") Long excludeId);

    @Query("select r from Room r join fetch r.category order by r.floor, r.number")
    List<Room> findAllOrdered();

    @Query("select r from Room r join fetch r.category where r.active = true order by r.floor, r.number")
    List<Room> findActiveOrdered();

    @Query("select r from Room r join fetch r.category where r.active = true and r.housekeepingStatus in :statuses order by r.floor, r.number")
    List<Room> findActiveByStatuses(@Param("statuses") Collection<HousekeepingStatus> statuses);

    long countByCategoryId(Long categoryId);

    long countByActiveTrue();

    long countByActiveTrueAndHousekeepingStatus(HousekeepingStatus status);
}

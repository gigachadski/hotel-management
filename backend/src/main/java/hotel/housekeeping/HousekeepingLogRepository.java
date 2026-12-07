package hotel.housekeeping;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HousekeepingLogRepository extends JpaRepository<HousekeepingLog, Long> {

    @Query("select l from HousekeepingLog l where l.roomId = :roomId order by l.createdAt desc")
    List<HousekeepingLog> findRecentByRoom(@Param("roomId") Long roomId, Pageable pageable);

    @Query("select l from HousekeepingLog l order by l.createdAt desc")
    List<HousekeepingLog> findRecent(Pageable pageable);
}

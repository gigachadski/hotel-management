package hotel.room;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RoomCategoryRepository extends JpaRepository<RoomCategory, Long> {

    @Query("select c from RoomCategory c order by c.sortOrder, c.name")
    List<RoomCategory> findAllOrdered();

    @Query("select count(c) > 0 from RoomCategory c where lower(c.name) = lower(:name) and (:excludeId is null or c.id <> :excludeId)")
    boolean existsByName(@Param("name") String name, @Param("excludeId") Long excludeId);
}

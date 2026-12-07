package hotel.user;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmail(@Param("email") String email);

    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email)")
    boolean existsByEmail(@Param("email") String email);

    long countByRoleAndBlockedFalse(Role role);

    @Query("""
            select u from User u
            where (:role is null or u.role = :role)
              and (:blocked is null or u.blocked = :blocked)
              and (:search = ''
                   or lower(u.email) like concat('%', :search, '%')
                   or lower(u.firstName) like concat('%', :search, '%')
                   or lower(u.lastName) like concat('%', :search, '%')
                   or coalesce(u.phone, '') like concat('%', :search, '%'))
            """)
    Page<User> search(@Param("search") String search, @Param("role") Role role,
                      @Param("blocked") Boolean blocked, Pageable pageable);
}

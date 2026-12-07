package hotel.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

    @Query("select s from UserSession s join fetch s.user where s.id = :id")
    Optional<UserSession> findWithUser(@Param("id") UUID id);

    @Query("select s from UserSession s join fetch s.user where s.refreshTokenHash = :hash")
    Optional<UserSession> findByRefreshTokenHash(@Param("hash") String hash);

    @Query("""
            select s from UserSession s
            where s.user.id = :userId and s.revokedAt is null and s.expiresAt > :now
            order by s.lastUsedAt desc
            """)
    List<UserSession> findActiveByUser(@Param("userId") Long userId, @Param("now") Instant now);

    @Modifying
    @Query("""
            update UserSession s set s.revokedAt = :now
            where s.user.id = :userId and s.revokedAt is null and (:exceptId is null or s.id <> :exceptId)
            """)
    int revokeAllForUser(@Param("userId") Long userId, @Param("exceptId") UUID exceptId, @Param("now") Instant now);

    @Modifying
    @Query("delete from UserSession s where s.expiresAt < :threshold or (s.revokedAt is not null and s.revokedAt < :threshold)")
    int deleteStale(@Param("threshold") Instant threshold);
}

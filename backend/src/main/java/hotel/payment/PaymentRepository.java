package hotel.payment;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.publicId = :publicId")
    Optional<Payment> findByPublicIdForUpdate(@Param("publicId") UUID publicId);

    @Query("select p from Payment p join fetch p.booking where p.publicId = :publicId")
    Optional<Payment> findByPublicId(@Param("publicId") UUID publicId);

    Optional<Payment> findByProviderSessionId(String providerSessionId);

    @Query("select p from Payment p where p.booking.id = :bookingId order by p.createdAt, p.id")
    List<Payment> findByBooking(@Param("bookingId") Long bookingId);

    @Query("""
            select p from Payment p
            where p.booking.id = :bookingId and p.status = hotel.payment.Payment.Status.PENDING
              and p.method = hotel.payment.Payment.Method.ONLINE
            """)
    List<Payment> findPendingOnline(@Param("bookingId") Long bookingId);

    @Query(value = """
            select p from Payment p join fetch p.booking b join fetch b.room
            where (:type is null or p.type = :type)
              and (:status is null or p.status = :status)
              and (:method is null or p.method = :method)
              and p.createdAt >= :from and p.createdAt < :to
            """, countQuery = """
            select count(p) from Payment p
            where (:type is null or p.type = :type)
              and (:status is null or p.status = :status)
              and (:method is null or p.method = :method)
              and p.createdAt >= :from and p.createdAt < :to
            """)
    Page<Payment> search(@Param("type") Payment.Type type, @Param("status") Payment.Status status,
                         @Param("method") Payment.Method method, @Param("from") Instant from,
                         @Param("to") Instant to, Pageable pageable);

    /** Сума успішних транзакцій заданого типу за період. */
    @Query("""
            select coalesce(sum(p.amount), 0) from Payment p
            where p.type = :type and p.status = hotel.payment.Payment.Status.SUCCEEDED
              and p.completedAt >= :from and p.completedAt < :to
            """)
    BigDecimal sumSucceeded(@Param("type") Payment.Type type, @Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select p.method, coalesce(sum(p.amount), 0) from Payment p
            where p.type = hotel.payment.Payment.Type.PAYMENT
              and p.status = hotel.payment.Payment.Status.SUCCEEDED
              and p.completedAt >= :from and p.completedAt < :to
            group by p.method
            """)
    List<Object[]> sumPaymentsByMethod(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select count(p) from Payment p
            where p.status = hotel.payment.Payment.Status.SUCCEEDED and p.type = :type
              and p.completedAt >= :from and p.completedAt < :to
            """)
    long countSucceeded(@Param("type") Payment.Type type, @Param("from") Instant from, @Param("to") Instant to);
}

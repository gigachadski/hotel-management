package hotel.booking;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.booking.BookingDtos.BookingDto;
import hotel.payment.Payment;
import hotel.payment.PaymentRepository;
import hotel.room.HousekeepingStatus;
import hotel.room.Room;
import hotel.room.RoomRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Показники для панелі управління адміністратора.
 */
@Service
public class DashboardService {

    private final RoomRepository rooms;
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final BookingMapper mapper;
    private final Clock clock;

    public DashboardService(RoomRepository rooms, BookingRepository bookings, PaymentRepository payments,
                            BookingMapper mapper, Clock clock) {
        this.rooms = rooms;
        this.bookings = bookings;
        this.payments = payments;
        this.mapper = mapper;
        this.clock = clock;
    }

    public record DashboardDto(LocalDate date, long totalRooms, long occupiedRooms, long vacantCleanRooms,
                               long dirtyRooms, long inspectionRooms, long outOfOrderRooms, int occupancyPercent,
                               long inHouseGuests, List<BookingDto> arrivals, List<BookingDto> departures,
                               BigDecimal revenueToday, BigDecimal revenueMonth, long pendingBookings,
                               long refundRequests) {
    }

    @Transactional(readOnly = true)
    public DashboardDto dashboard() {
        LocalDate today = LocalDate.now(clock);
        ZoneId zone = clock.getZone();
        List<Room> active = rooms.findActiveOrdered();
        List<Booking> inHouse = bookings.findInHouse();
        Set<Long> occupiedIds = inHouse.stream().map(b -> b.getRoom().getId()).collect(Collectors.toSet());
        long occupied = active.stream().filter(r -> occupiedIds.contains(r.getId())).count();
        long vacantClean = active.stream()
                .filter(r -> !occupiedIds.contains(r.getId()) && r.getHousekeepingStatus() == HousekeepingStatus.CLEAN)
                .count();
        long dirty = active.stream().filter(r -> r.getHousekeepingStatus() == HousekeepingStatus.DIRTY
                || r.getHousekeepingStatus() == HousekeepingStatus.IN_PROGRESS).count();
        long inspection = active.stream().filter(r -> r.getHousekeepingStatus() == HousekeepingStatus.INSPECTION).count();
        long outOfOrder = active.stream().filter(r -> r.getHousekeepingStatus() == HousekeepingStatus.OUT_OF_ORDER).count();
        long sellable = active.size() - outOfOrder;
        int occupancy = sellable <= 0 ? 0 : (int) Math.round(occupied * 100.0 / sellable);

        Instant dayStart = today.atStartOfDay(zone).toInstant();
        Instant dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant();
        Instant monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant();

        return new DashboardDto(today, active.size(), occupied, vacantClean, dirty, inspection, outOfOrder, occupancy,
                inHouse.stream().mapToLong(Booking::getGuestsCount).sum(),
                bookings.findArrivalsUpTo(today).stream().map(mapper::toDto).toList(),
                bookings.findDeparturesUpTo(today).stream().map(mapper::toDto).toList(),
                revenue(dayStart, dayEnd), revenue(monthStart, dayEnd),
                bookings.countPending(), bookings.countByRefundRequestedTrue());
    }

    private BigDecimal revenue(Instant from, Instant to) {
        return payments.sumSucceeded(Payment.Type.PAYMENT, from, to)
                .subtract(payments.sumSucceeded(Payment.Type.REFUND, from, to))
                .setScale(2, RoundingMode.HALF_UP);
    }
}

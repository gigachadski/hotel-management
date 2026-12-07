package hotel.booking;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.common.ApiException;
import hotel.config.AppProperties;
import hotel.room.HousekeepingStatus;
import hotel.room.Room;
import hotel.room.RoomDtos.DateSuggestion;
import hotel.room.RoomDtos.RoomDto;
import hotel.room.RoomDtos.RoomOffer;
import hotel.room.RoomDtos.SearchCriteria;
import hotel.room.RoomDtos.SearchResponse;
import hotel.room.RoomRepository;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Пошук вільних номерів (UC-02, FR-05).
 * <p>
 * Номер вважається вільним, якщо для нього не існує активного бронювання, інтервал якого
 * перетинається з запитаним. Перевірка виконується одним SQL-запитом із підзапитом NOT EXISTS,
 * що використовує індекс (room_id, check_in, check_out).
 */
@Service
public class AvailabilityService {

    private static final int SUGGESTION_RANGE_DAYS = 21;
    private static final int MAX_SUGGESTIONS = 3;

    private final RoomRepository rooms;
    private final BookingRepository bookings;
    private final PricingService pricing;
    private final AppProperties properties;
    private final Clock clock;

    public AvailabilityService(RoomRepository rooms, BookingRepository bookings, PricingService pricing,
                               AppProperties properties, Clock clock) {
        this.rooms = rooms;
        this.bookings = bookings;
        this.pricing = pricing;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SearchResponse search(SearchCriteria criteria) {
        boolean withDates = criteria.checkIn() != null || criteria.checkOut() != null;
        if (withDates) {
            validateStay(criteria.checkIn(), criteria.checkOut(), false);
        }
        int guests = criteria.guests() == null ? 1 : criteria.guests();
        if (guests < 1 || guests > 20) {
            throw ApiException.badRequest("INVALID_GUESTS", "Кількість гостей має бути від 1 до 20");
        }
        if (criteria.minPrice() != null && criteria.maxPrice() != null
                && criteria.minPrice().compareTo(criteria.maxPrice()) > 0) {
            throw ApiException.badRequest("INVALID_PRICE_RANGE", "Мінімальна ціна не може перевищувати максимальну");
        }

        List<Room> found = rooms.findAll(specification(criteria, guests, criteria.checkIn(), criteria.checkOut()),
                sort(criteria.sort()));
        List<RoomOffer> offers = found.stream()
                .map(room -> new RoomOffer(RoomDto.publicView(room),
                        withDates ? pricing.quote(room, criteria.checkIn(), criteria.checkOut(), guests) : null))
                .toList();

        List<DateSuggestion> suggestions = withDates && offers.isEmpty()
                ? suggestDates(criteria, guests) : List.of();
        return new SearchResponse(offers, suggestions);
    }

    /** Чи вільний номер на вказаний період (без урахування бронювання excludeBookingId). */
    @Transactional(readOnly = true)
    public boolean isAvailable(Long roomId, LocalDate checkIn, LocalDate checkOut, Long excludeBookingId) {
        return !bookings.existsOverlap(roomId, checkIn, checkOut, excludeBookingId, BookingStatus.ACTIVE);
    }

    /**
     * Перевірка дат проживання.
     *
     * @param allowPastCheckIn дозволити дату заїзду в минулому (редагування поточного проживання)
     */
    public void validateStay(LocalDate checkIn, LocalDate checkOut, boolean allowPastCheckIn) {
        if (checkIn == null || checkOut == null) {
            throw ApiException.badRequest("DATES_REQUIRED", "Вкажіть дати заїзду та виїзду");
        }
        LocalDate today = LocalDate.now(clock);
        if (!allowPastCheckIn && checkIn.isBefore(today)) {
            throw ApiException.badRequest("CHECKIN_IN_PAST", "Дата заїзду не може бути в минулому");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw ApiException.badRequest("INVALID_DATES", "Дата виїзду має бути пізнішою за дату заїзду");
        }
        long nights = ChronoUnit.DAYS.between(checkIn, checkOut);
        if (nights > properties.booking().maxNights()) {
            throw ApiException.badRequest("STAY_TOO_LONG",
                    "Максимальна тривалість проживання — " + properties.booking().maxNights() + " ночей");
        }
        if (checkIn.isAfter(today.plusDays(properties.booking().maxAdvanceDays()))) {
            throw ApiException.badRequest("TOO_FAR_AHEAD", "Бронювання можливе не більше ніж на рік наперед");
        }
    }

    /**
     * Якщо на обрані дати вільних номерів немає, пропонує найближчі дати з тією ж тривалістю (UC-02, розширення).
     */
    private List<DateSuggestion> suggestDates(SearchCriteria criteria, int guests) {
        LocalDate today = LocalDate.now(clock);
        long nights = ChronoUnit.DAYS.between(criteria.checkIn(), criteria.checkOut());
        List<DateSuggestion> result = new ArrayList<>();
        for (int shift = 1; shift <= SUGGESTION_RANGE_DAYS && result.size() < MAX_SUGGESTIONS; shift++) {
            for (int sign : new int[]{-1, 1}) {
                LocalDate in = criteria.checkIn().plusDays((long) sign * shift);
                if (in.isBefore(today) || result.size() >= MAX_SUGGESTIONS) {
                    continue;
                }
                LocalDate out = in.plusDays(nights);
                long count = rooms.count(specification(criteria, guests, in, out));
                if (count > 0) {
                    result.add(new DateSuggestion(in, out, count));
                }
            }
        }
        result.sort((a, b) -> a.checkIn().compareTo(b.checkIn()));
        return result;
    }

    private Specification<Room> specification(SearchCriteria c, int guests, LocalDate checkIn, LocalDate checkOut) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isTrue(root.get("active")));
            predicates.add(cb.notEqual(root.get("housekeepingStatus"), HousekeepingStatus.OUT_OF_ORDER));
            predicates.add(cb.greaterThanOrEqualTo(root.get("capacity"), guests));
            if (c.minBeds() != null && c.minBeds() > 0) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("beds"), c.minBeds()));
            }
            if (c.categoryIds() != null && !c.categoryIds().isEmpty()) {
                predicates.add(root.get("category").get("id").in(c.categoryIds()));
            }
            if (c.minPrice() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("pricePerNight"), c.minPrice()));
            }
            if (c.maxPrice() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("pricePerNight"), c.maxPrice()));
            }
            if (checkIn != null && checkOut != null) {
                Subquery<Long> overlapping = query.subquery(Long.class);
                Root<Booking> b = overlapping.from(Booking.class);
                overlapping.select(b.get("id")).where(
                        cb.equal(b.get("room"), root),
                        b.get("status").in(BookingStatus.ACTIVE),
                        cb.lessThan(b.get("checkIn"), checkOut),
                        cb.greaterThan(b.get("checkOut"), checkIn));
                predicates.add(cb.not(cb.exists(overlapping)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static Sort sort(String sort) {
        if (sort == null) {
            return Sort.by("pricePerNight").and(Sort.by("number"));
        }
        return switch (sort) {
            case "price_desc" -> Sort.by(Sort.Direction.DESC, "pricePerNight").and(Sort.by("number"));
            case "capacity" -> Sort.by(Sort.Direction.DESC, "capacity").and(Sort.by("pricePerNight"));
            case "number" -> Sort.by("number");
            default -> Sort.by("pricePerNight").and(Sort.by("number"));
        };
    }
}

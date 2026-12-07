package hotel.room;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import hotel.booking.AvailabilityService;
import hotel.booking.PricingService;
import hotel.common.ApiException;
import hotel.room.RoomDtos.BusyPeriod;
import hotel.room.RoomDtos.CategoryDto;
import hotel.room.RoomDtos.QuoteResponse;
import hotel.room.RoomDtos.RoomDto;
import hotel.room.RoomDtos.SearchCriteria;
import hotel.room.RoomDtos.SearchResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Публічний API номерів: пошук і фільтрація (ТЗ 4.1.2.4), деталі номера, розрахунок вартості.
 */
@RestController
@RequestMapping("/api")
public class PublicRoomController {

    private final AvailabilityService availability;
    private final RoomService roomService;
    private final RoomRepository roomRepository;
    private final PricingService pricing;

    public PublicRoomController(AvailabilityService availability, RoomService roomService,
                                RoomRepository roomRepository, PricingService pricing) {
        this.availability = availability;
        this.roomService = roomService;
        this.roomRepository = roomRepository;
        this.pricing = pricing;
    }

    @GetMapping("/categories")
    public List<CategoryDto> categories() {
        return roomService.categories();
    }

    @GetMapping("/rooms/search")
    public SearchResponse search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
            @RequestParam(required = false) Integer guests,
            @RequestParam(required = false) List<Long> categoryIds,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Integer minBeds,
            @RequestParam(required = false) String sort) {
        return availability.search(new SearchCriteria(checkIn, checkOut, guests, categoryIds, minPrice, maxPrice,
                minBeds, sort));
    }

    @GetMapping("/rooms/{id}")
    public RoomDto room(@PathVariable Long id) {
        return roomService.getPublic(id);
    }

    @GetMapping("/rooms/{id}/busy")
    public List<BusyPeriod> busy(@PathVariable Long id,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return roomService.busyPeriods(id, from, to);
    }

    /** Розрахунок підсумкової вартості проживання та перевірка доступності (UC-11). */
    @GetMapping("/rooms/{id}/quote")
    public QuoteResponse quote(@PathVariable Long id,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
                               @RequestParam(defaultValue = "1") int guests) {
        Room room = roomRepository.findById(id).filter(Room::isActive)
                .orElseThrow(() -> ApiException.notFound("Номер не знайдено"));
        availability.validateStay(checkIn, checkOut, false);
        if (guests < 1 || guests > room.getCapacity()) {
            throw ApiException.badRequest("CAPACITY_EXCEEDED", "Номер розрахований на 1–" + room.getCapacity() + " гостей");
        }
        boolean available = room.getHousekeepingStatus() != HousekeepingStatus.OUT_OF_ORDER
                && availability.isAvailable(id, checkIn, checkOut, null);
        return new QuoteResponse(pricing.quote(room, checkIn, checkOut, guests), available);
    }
}

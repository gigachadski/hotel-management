package hotel.room;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import hotel.booking.PricingService.Quote;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * DTO модуля номерного фонду.
 */
public final class RoomDtos {

    private RoomDtos() {
    }

    public record CategoryDto(Long id, String name, String description, int sortOrder) {
        public static CategoryDto from(RoomCategory c) {
            return new CategoryDto(c.getId(), c.getName(), c.getDescription(), c.getSortOrder());
        }
    }

    public record CategoryRequest(
            @NotBlank(message = "Вкажіть назву категорії") @Size(max = 100, message = "Назва задовга") String name,
            @Size(max = 1000, message = "Опис задовгий") String description,
            @Min(value = 0, message = "Порядок не може бути від'ємним") @Max(1000) int sortOrder) {
    }

    public record PhotoDto(Long id, String url) {
    }

    /**
     * Номер для відображення. Поля housekeepingStatus, cleaningType, active, occupied заповнюються лише для персоналу.
     */
    public record RoomDto(Long id, String number, String name, Long categoryId, String categoryName, int floor,
                          int capacity, int beds, BigDecimal areaSqm, BigDecimal pricePerNight, String description,
                          List<String> amenities, List<PhotoDto> photos, HousekeepingStatus housekeepingStatus,
                          CleaningType cleaningType, Boolean active, Boolean occupied, Instant housekeepingUpdatedAt) {

        public static RoomDto publicView(Room r) {
            return new RoomDto(r.getId(), r.getNumber(), r.getName(), r.getCategory().getId(), r.getCategory().getName(),
                    r.getFloor(), r.getCapacity(), r.getBeds(), r.getAreaSqm(), r.getPricePerNight(), r.getDescription(),
                    r.getAmenityList(), photos(r), null, null, null, null, null);
        }

        public static RoomDto staffView(Room r, boolean occupied) {
            return new RoomDto(r.getId(), r.getNumber(), r.getName(), r.getCategory().getId(), r.getCategory().getName(),
                    r.getFloor(), r.getCapacity(), r.getBeds(), r.getAreaSqm(), r.getPricePerNight(), r.getDescription(),
                    r.getAmenityList(), photos(r), r.getHousekeepingStatus(), r.getCleaningType(), r.isActive(), occupied,
                    r.getHousekeepingUpdatedAt());
        }

        private static List<PhotoDto> photos(Room r) {
            return r.getPhotos().stream().map(p -> new PhotoDto(p.getId(), p.getUrl())).toList();
        }
    }

    /** Створення / редагування номера адміністратором (UC-07, FR-10). */
    public record RoomRequest(
            @NotBlank(message = "Вкажіть номер кімнати")
            @Size(max = 10, message = "Номер задовгий")
            @Pattern(regexp = "[\\p{L}0-9-]+", message = "Номер може містити лише літери, цифри та дефіс")
            String number,
            @NotBlank(message = "Вкажіть назву") @Size(max = 150, message = "Назва задовга") String name,
            @NotNull(message = "Оберіть категорію") Long categoryId,
            @Min(value = -2, message = "Некоректний поверх") @Max(value = 200, message = "Некоректний поверх") int floor,
            @Min(value = 1, message = "Місткість від 1 до 20") @Max(value = 20, message = "Місткість від 1 до 20") int capacity,
            @Min(value = 1, message = "Спальних місць від 1 до 20") @Max(value = 20, message = "Спальних місць від 1 до 20") int beds,
            @DecimalMin(value = "1.0", message = "Площа має бути додатною")
            @DecimalMax(value = "9999.9", message = "Площа завелика")
            BigDecimal areaSqm,
            @NotNull(message = "Вкажіть ціну за ніч")
            @DecimalMin(value = "1.00", message = "Ціна має бути більшою за 0")
            @DecimalMax(value = "1000000.00", message = "Ціна завелика")
            @Digits(integer = 8, fraction = 2, message = "Не більше 2 знаків після коми")
            BigDecimal pricePerNight,
            @Size(max = 4000, message = "Опис задовгий") String description,
            @Size(max = 30, message = "Забагато зручностей") List<@Size(max = 60) String> amenities,
            Boolean active) {
    }

    public record HousekeepingUpdateRequest(@NotNull(message = "Оберіть статус") HousekeepingStatus status,
                                            @Size(max = 500) String note) {
    }

    public record InspectionRequest(boolean approved, @Size(max = 500) String note) {
    }

    /** Критерії пошуку номерів (ТЗ 4.1.2.4). */
    public record SearchCriteria(LocalDate checkIn, LocalDate checkOut, Integer guests, List<Long> categoryIds,
                                 BigDecimal minPrice, BigDecimal maxPrice, Integer minBeds, String sort) {
    }

    public record RoomOffer(RoomDto room, Quote quote) {
    }

    public record DateSuggestion(LocalDate checkIn, LocalDate checkOut, long availableRooms) {
    }

    public record SearchResponse(List<RoomOffer> rooms, List<DateSuggestion> suggestions) {
    }

    public record QuoteResponse(Quote quote, boolean available) {
    }

    /** Зайнятий період номера (для календаря вибору дат). */
    public record BusyPeriod(LocalDate checkIn, LocalDate checkOut) {
    }
}

package hotel.hotel;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import hotel.config.AppProperties;

import java.math.BigDecimal;

/**
 * Загальна інформація про готель для головної сторінки.
 */
@RestController
@RequestMapping("/api/hotel")
public class HotelInfoController {

    private final AppProperties properties;

    public HotelInfoController(AppProperties properties) {
        this.properties = properties;
    }

    public record HotelInfo(String name, String description, String address, String phone, String email,
                            String checkInTime, String checkOutTime, String currency,
                            BigDecimal touristTaxPerGuestNight, int freeCancellationDays,
                            int lateCancellationRefundPercent, long unpaidHoldMinutes, int maxNights) {
    }

    @GetMapping("/info")
    public HotelInfo info() {
        AppProperties.Hotel h = properties.hotel();
        return new HotelInfo(h.name(), h.description(), h.address(), h.phone(), h.email(), h.checkInTime(),
                h.checkOutTime(), h.currency(), properties.pricing().touristTaxPerGuestNight(),
                properties.booking().freeCancellationDays(), properties.booking().lateCancellationRefundPercent(),
                properties.booking().unpaidHold().toMinutes(), properties.booking().maxNights());
    }
}

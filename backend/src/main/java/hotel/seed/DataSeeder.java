package hotel.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import hotel.booking.Booking;
import hotel.booking.BookingEvent;
import hotel.booking.BookingEventRepository;
import hotel.booking.BookingRepository;
import hotel.booking.BookingSource;
import hotel.booking.BookingStatus;
import hotel.booking.PricingService;
import hotel.common.FileStorageService;
import hotel.common.Tokens;
import hotel.config.AppProperties;
import hotel.payment.Payment;
import hotel.payment.PaymentRepository;
import hotel.room.CleaningType;
import hotel.room.HousekeepingStatus;
import hotel.room.Room;
import hotel.room.RoomCategory;
import hotel.room.RoomCategoryRepository;
import hotel.room.RoomPhoto;
import hotel.room.RoomRepository;
import hotel.user.Role;
import hotel.user.User;
import hotel.user.UserRepository;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Початкове наповнення бази даних:
 * <ul>
 *   <li>облікові записи адміністратора, покоївки та тестового гостя (якщо користувачів ще немає);</li>
 *   <li>демонстраційні категорії, номери з ілюстраціями та бронювання на різних етапах
 *       життєвого циклу (якщо {@code app.seed.demo-data=true} і номерів ще немає).</li>
 * </ul>
 */
@Component
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository users;
    private final RoomCategoryRepository categories;
    private final RoomRepository rooms;
    private final BookingRepository bookings;
    private final BookingEventRepository bookingEvents;
    private final PaymentRepository payments;
    private final PricingService pricing;
    private final FileStorageService storage;
    private final PasswordEncoder passwordEncoder;
    private final JdbcClient jdbc;
    private final AppProperties properties;
    private final Clock clock;
    private final TransactionTemplate tx;

    public DataSeeder(UserRepository users, RoomCategoryRepository categories, RoomRepository rooms,
                      BookingRepository bookings, BookingEventRepository bookingEvents, PaymentRepository payments,
                      PricingService pricing, FileStorageService storage, PasswordEncoder passwordEncoder,
                      JdbcClient jdbc, AppProperties properties, Clock clock, PlatformTransactionManager txManager) {
        this.users = users;
        this.categories = categories;
        this.rooms = rooms;
        this.bookings = bookings;
        this.bookingEvents = bookingEvents;
        this.payments = payments;
        this.pricing = pricing;
        this.storage = storage;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> {
            if (users.count() == 0) {
                seedUsers();
            }
            if (properties.seed().demoData() && rooms.count() == 0) {
                Map<String, Room> roomMap = seedRooms();
                seedBookings(roomMap);
            }
        });
    }

    // ---------- Користувачі ----------

    private void seedUsers() {
        AppProperties.Seed seed = properties.seed();
        users.save(user(seed.adminEmail(), seed.adminPassword(), "Ігор", "Адміністратор", "+380441234567", Role.ADMIN));
        users.save(user(seed.housekeeperEmail(), seed.housekeeperPassword(), "Марія", "Коваль", "+380671112233",
                Role.HOUSEKEEPER));
        users.save(user(seed.guestEmail(), seed.guestPassword(), "Олена", "Петренко", "+380501234567", Role.GUEST));
        log.info("Створено початкові облікові записи: адміністратор {}, покоївка {}, гість {}",
                seed.adminEmail(), seed.housekeeperEmail(), seed.guestEmail());
    }

    private User user(String email, String password, String first, String last, String phone, Role role) {
        User u = new User();
        u.setEmail(email.toLowerCase());
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setFirstName(first);
        u.setLastName(last);
        u.setPhone(phone);
        u.setRole(role);
        return u;
    }

    // ---------- Номерний фонд ----------

    private Map<String, Room> seedRooms() {
        RoomCategory standard = categories.save(new RoomCategory("Стандарт",
                "Затишні номери з усім необхідним для комфортного відпочинку.", 1));
        RoomCategory superior = categories.save(new RoomCategory("Покращений",
                "Просторіші номери з балконом або робочою зоною.", 2));
        RoomCategory deluxe = categories.save(new RoomCategory("Делюкс",
                "Номери з панорамними вікнами, зоною відпочинку та преміальною косметикою.", 3));
        RoomCategory family = categories.save(new RoomCategory("Сімейний",
                "Номери для родин з дітьми: кілька спальних місць та окрема зона.", 4));
        RoomCategory suite = categories.save(new RoomCategory("Люкс",
                "Апартаменти з вітальнею, спальнею та видом на місто.", 5));

        List<String> base = List.of("Wi-Fi", "Кондиціонер", "Smart TV", "Душова кабіна", "Фен", "Чайник");
        List<String> superiorExtra = List.of("Wi-Fi", "Кондиціонер", "Smart TV", "Балкон", "Робочий стіл", "Міні-бар", "Сейф");
        List<String> deluxeExtra = List.of("Wi-Fi", "Кондиціонер", "Smart TV 55\"", "Панорамне вікно", "Ванна",
                "Кавомашина", "Міні-бар", "Халати та капці", "Сейф");
        List<String> familyExtra = List.of("Wi-Fi", "Кондиціонер", "Smart TV", "Дитяче ліжечко за запитом",
                "Холодильник", "Мікрохвильова піч", "Ванна");
        List<String> suiteExtra = List.of("Wi-Fi", "Кондиціонер", "Вітальня", "Два телевізори", "Ванна з гідромасажем",
                "Кавомашина", "Міні-бар", "Халати та капці", "Вид на місто", "Сніданок у номер");

        Map<String, Room> map = new HashMap<>();
        Object[][] data = {
                {"101", "Стандарт з двоспальним ліжком", standard, 1, 2, 1, "18", "1600", base},
                {"102", "Стандарт Twin", standard, 1, 2, 2, "18", "1650", base},
                {"103", "Одномісний стандарт", standard, 1, 1, 1, "14", "1200", base},
                {"104", "Стандарт з видом на внутрішній дворик", standard, 1, 2, 1, "19", "1700", base},
                {"201", "Покращений з балконом", superior, 2, 2, 1, "24", "2300", superiorExtra},
                {"202", "Покращений Twin", superior, 2, 2, 2, "24", "2300", superiorExtra},
                {"203", "Покращений з робочою зоною", superior, 2, 3, 2, "26", "2600", superiorExtra},
                {"204", "Делюкс з панорамним вікном", deluxe, 2, 2, 1, "30", "3200", deluxeExtra},
                {"205", "Делюкс King", deluxe, 2, 3, 2, "32", "3500", deluxeExtra},
                {"301", "Сімейний номер", family, 3, 4, 3, "38", "4200", familyExtra},
                {"302", "Сімейний з двома спальнями", family, 3, 5, 4, "45", "4900", familyExtra},
                {"303", "Люкс «Калина»", suite, 3, 2, 1, "52", "6500", suiteExtra},
                {"304", "Президентський люкс", suite, 3, 4, 2, "70", "9800", suiteExtra},
        };
        for (Object[] row : data) {
            Room room = new Room();
            room.setNumber((String) row[0]);
            room.setName((String) row[1]);
            room.setCategory((RoomCategory) row[2]);
            room.setFloor((Integer) row[3]);
            room.setCapacity((Integer) row[4]);
            room.setBeds((Integer) row[5]);
            room.setAreaSqm(new BigDecimal((String) row[6]));
            room.setPricePerNight(new BigDecimal((String) row[7]));
            @SuppressWarnings("unchecked")
            List<String> amenities = (List<String>) row[8];
            room.setAmenityList(amenities);
            room.setDescription(description(room));
            // справжні фото номерів (Wikimedia Commons, вільні ліцензії; автори — /photo-credits.html)
            for (int i = 1; ; i++) {
                ClassPathResource photo = new ClassPathResource("seed/rooms/" + room.getNumber() + "-" + i + ".jpg");
                if (!photo.exists()) {
                    break;
                }
                try (InputStream in = photo.getInputStream()) {
                    String file = storage.storeBytes("rooms", "jpg", in.readAllBytes());
                    room.getPhotos().add(new RoomPhoto(room, file, i - 1));
                } catch (IOException e) {
                    throw new UncheckedIOException("Не вдалося прочитати фото номера " + room.getNumber(), e);
                }
            }
            rooms.save(room);
            map.put(room.getNumber(), room);
        }
        log.info("Створено демонстраційний номерний фонд: {} номерів", map.size());
        return map;
    }

    private static String description(Room room) {
        return switch (room.getCategory().getName()) {
            case "Стандарт" -> "Світлий номер площею " + room.getAreaSqm().stripTrailingZeros().toPlainString()
                    + " м² з якісним ортопедичним матрацом, робочим місцем і сучасною ванною кімнатою. "
                    + "Ідеальний вибір для ділової поїздки чи короткого відпочинку.";
            case "Покращений" -> "Простора кімната з природним освітленням, зоною для роботи та всім необхідним "
                    + "для тривалого проживання. Тиха сторона будинку.";
            case "Делюкс" -> "Елегантний номер з панорамним вікном, зоною відпочинку, кавомашиною та "
                    + "преміальною косметикою. Щоденне прибирання та вечірня підготовка ліжка.";
            case "Сімейний" -> "Номер для всієї родини: кілька спальних місць, холодильник, мікрохвильова піч і "
                    + "дитяче ліжечко за запитом.";
            default -> "Розкішні апартаменти з окремою вітальнею, спальнею з ліжком king-size та видом на місто. "
                    + "Сніданок у номер включено.";
        };
    }

    // ---------- Демонстраційні бронювання ----------

    private void seedBookings(Map<String, Room> r) {
        LocalDate t = LocalDate.now(clock);
        User guest = users.findByEmail(properties.seed().guestEmail()).orElse(null);
        User admin = users.findByEmail(properties.seed().adminEmail()).orElse(null);

        Booking b1 = booking(r.get("201"), null, "Андрій", "Шевченко", "andrii.shevchenko@example.com", "+380631112233",
                2, t.minusDays(2), t.plusDays(2), BookingStatus.CHECKED_IN, BookingSource.ADMIN, admin);
        pay(b1, Payment.Method.CASH, t.minusDays(2), admin);

        Booking b2 = booking(r.get("301"), null, "Ірина", "Бондаренко", "iryna.bondarenko@example.com", "+380509998877",
                3, t.minusDays(1), t.plusDays(3), BookingStatus.CHECKED_IN, BookingSource.ONLINE, null);
        payOnline(b2, t.minusDays(5));

        Booking b3 = booking(r.get("102"), null, "Максим", "Ткаченко", "maksym.tkachenko@example.com", "+380674445566",
                1, t.minusDays(3), t, BookingStatus.CHECKED_IN, BookingSource.ADMIN, admin);
        pay(b3, Payment.Method.CARD_TERMINAL, t.minusDays(3), admin);

        Booking b4 = booking(r.get("203"), null, "Віктор", "Литвиненко", "viktor.lytvynenko@example.com", "+380992223344",
                2, t.minusDays(2), t, BookingStatus.CHECKED_OUT, BookingSource.ADMIN, admin);
        pay(b4, Payment.Method.CASH, t.minusDays(2), admin);

        Booking b5 = booking(r.get("101"), guest, null, null, null, null,
                2, t, t.plusDays(2), BookingStatus.CONFIRMED, BookingSource.ONLINE, guest);
        payOnline(b5, t.minusDays(7));

        booking(r.get("204"), null, "Сергій", "Мельник", "serhii.melnyk@example.com", "+380661234321",
                2, t, t.plusDays(1), BookingStatus.CONFIRMED, BookingSource.ADMIN, admin);

        booking(r.get("205"), null, "Наталія", "Кравчук", "natalia.kravchuk@example.com", "+380937778899",
                2, t.plusDays(4), t.plusDays(6), BookingStatus.PENDING, BookingSource.ADMIN, admin);

        Booking b8 = booking(r.get("303"), guest, null, null, null, null,
                2, t.plusDays(7), t.plusDays(10), BookingStatus.CONFIRMED, BookingSource.ONLINE, guest);
        payOnline(b8, t.minusDays(1));

        Booking b9 = booking(r.get("202"), guest, null, null, null, null,
                2, t.plusDays(3), t.plusDays(5), BookingStatus.CANCELLED, BookingSource.ONLINE, guest);
        payOnline(b9, t.minusDays(10));
        b9.setCancelledAt(clock.instant().minus(Duration.ofHours(5)));
        b9.setCancellationReason("Змінилися плани поїздки");
        b9.setRefundRequested(true);

        Booking b10 = booking(r.get("302"), null, "Олег", "Савченко", "oleh.savchenko@example.com", "+380955556677",
                4, t.plusDays(1), t.plusDays(4), BookingStatus.CONFIRMED, BookingSource.ADMIN, admin);
        partialPay(b10, new BigDecimal("5000.00"), t.minusDays(1), admin);

        Booking b11 = booking(r.get("101"), null, "Тетяна", "Гончаренко", "tetiana.honcharenko@example.com", "+380681239876",
                1, t.minusDays(9), t.minusDays(6), BookingStatus.CHECKED_OUT, BookingSource.ADMIN, admin);
        pay(b11, Payment.Method.CARD_TERMINAL, t.minusDays(9), admin);

        // стан номерів відповідно до сценарію
        setStatus(r.get("203"), HousekeepingStatus.DIRTY, CleaningType.DEPARTURE);
        setStatus(r.get("204"), HousekeepingStatus.DIRTY, CleaningType.DEPARTURE);
        setStatus(r.get("301"), HousekeepingStatus.DIRTY, CleaningType.STAYOVER);
        setStatus(r.get("103"), HousekeepingStatus.OUT_OF_ORDER, null);

        bookings.flush();
        log.info("Створено демонстраційні бронювання");
    }

    private Booking booking(Room room, User guest, String first, String last, String email, String phone, int guests,
                            LocalDate checkIn, LocalDate checkOut, BookingStatus status, BookingSource source,
                            User createdBy) {
        Booking b = new Booking();
        b.setCode(Tokens.randomCode(8));
        b.setRoom(room);
        b.setGuest(guest);
        b.setGuestFirstName(guest != null ? guest.getFirstName() : first);
        b.setGuestLastName(guest != null ? guest.getLastName() : last);
        b.setGuestEmail(guest != null ? guest.getEmail() : email);
        b.setGuestPhone(guest != null ? guest.getPhone() : phone);
        b.setStatus(status);
        b.setSource(source);
        b.setCreatedBy(createdBy);
        pricing.apply(b, pricing.quote(room, checkIn, checkOut, guests));
        Instant checkInInstant = checkIn.atTime(14, 5).atZone(clock.getZone()).toInstant();
        if (status == BookingStatus.CHECKED_IN || status == BookingStatus.CHECKED_OUT) {
            b.setCheckedInAt(checkInInstant);
        }
        if (status == BookingStatus.CHECKED_OUT) {
            b.setCheckedOutAt(checkOut.atTime(11, 20).atZone(clock.getZone()).toInstant()
                    .isAfter(clock.instant()) ? clock.instant().minus(Duration.ofMinutes(40))
                    : checkOut.atTime(11, 20).atZone(clock.getZone()).toInstant());
        }
        bookings.save(b);
        bookingEvents.save(new BookingEvent(b.getId(), "CREATED", "Бронювання створено (демонстраційні дані)",
                createdBy == null ? null : createdBy.getId(),
                createdBy == null ? "Гість онлайн" : createdBy.getFullName(), clock.instant()));
        return b;
    }

    private void pay(Booking b, Payment.Method method, LocalDate date, User admin) {
        Instant at = date.atTime(14, 10).atZone(clock.getZone()).toInstant();
        payments.save(new Payment(b, Payment.Type.PAYMENT, method, Payment.Status.SUCCEEDED, b.getTotalAmount(),
                properties.hotel().currency(), "Оплата на рецепції", admin, minNow(at)));
        b.setPaidAmount(b.getTotalAmount());
        b.recalculatePaymentStatus();
    }

    private void partialPay(Booking b, BigDecimal amount, LocalDate date, User admin) {
        Instant at = date.atTime(16, 30).atZone(clock.getZone()).toInstant();
        payments.save(new Payment(b, Payment.Type.PAYMENT, Payment.Method.CASH, Payment.Status.SUCCEEDED, amount,
                properties.hotel().currency(), "Передоплата готівкою", admin, minNow(at)));
        b.setPaidAmount(amount);
        b.recalculatePaymentStatus();
    }

    /** Онлайн-оплата разом із записом у тестовому шлюзі (щоб повернення коштів працювало). */
    private void payOnline(Booking b, LocalDate date) {
        Instant at = minNow(date.atTime(19, 45).atZone(clock.getZone()).toInstant());
        String sessionId = "cs_" + Tokens.randomToken(18);
        String txId = "tx_" + Tokens.randomToken(14);
        Payment p = new Payment(b, Payment.Type.PAYMENT, Payment.Method.ONLINE, Payment.Status.SUCCEEDED,
                b.getTotalAmount(), properties.hotel().currency(), "Онлайн-оплата бронювання " + b.getCode(),
                b.getGuest(), at);
        p.setProvider("sandbox");
        p.setProviderSessionId(sessionId);
        p.setProviderTransactionId(txId);
        p.setCardLast4("4242");
        payments.save(p);
        jdbc.sql("""
                        INSERT INTO gateway_sandbox_sessions (id, merchant_reference, amount, currency, description,
                          merchant_name, return_url, callback_url, status, transaction_id, card_last4, created_at,
                          expires_at, completed_at)
                        VALUES (:id, :ref, :amount, :currency, :description, :merchant, :ret, :cb, 'SUCCEEDED', :tx,
                          '4242', :at, :at, :at)
                        """)
                .param("id", sessionId)
                .param("ref", p.getPublicId().toString())
                .param("amount", p.getAmount())
                .param("currency", p.getCurrency())
                .param("description", "Бронювання " + b.getCode())
                .param("merchant", properties.hotel().name())
                .param("ret", properties.publicUrl() + "/payment/result")
                .param("cb", properties.payment().callbackUrl())
                .param("tx", txId)
                .param("at", Timestamp.from(at))
                .update();
        b.setPaidAmount(b.getTotalAmount());
        b.recalculatePaymentStatus();
    }

    private void setStatus(Room room, HousekeepingStatus status, CleaningType type) {
        room.setHousekeepingStatus(status);
        room.setCleaningType(type);
        room.setHousekeepingUpdatedAt(clock.instant());
    }

    private Instant minNow(Instant at) {
        return at.isAfter(clock.instant()) ? clock.instant() : at;
    }
}

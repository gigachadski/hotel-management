package hotel.booking;

import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import hotel.auth.AuthenticatedUser;
import hotel.booking.BookingDtos.AdminCreateBookingRequest;
import hotel.booking.BookingDtos.AdminUpdateBookingRequest;
import hotel.booking.BookingDtos.BookingDetailsDto;
import hotel.booking.BookingDtos.BookingDto;
import hotel.booking.BookingDtos.BookingEventDto;
import hotel.booking.BookingDtos.ChessBooking;
import hotel.booking.BookingDtos.ChessRoom;
import hotel.booking.BookingDtos.ChessboardDto;
import hotel.booking.BookingDtos.CreateBookingRequest;
import hotel.booking.BookingDtos.GuestInfo;
import hotel.booking.BookingDtos.PaymentDto;
import hotel.booking.BookingDtos.StatusActionRequest;
import hotel.common.ApiException;
import hotel.common.Formats;
import hotel.common.PageResponse;
import hotel.common.Tokens;
import hotel.common.ValidationRules;
import hotel.config.AppProperties;
import hotel.housekeeping.HousekeepingService;
import hotel.notification.NotificationService;
import hotel.payment.Payment;
import hotel.payment.PaymentRepository;
import hotel.room.CleaningType;
import hotel.room.HousekeepingStatus;
import hotel.room.Room;
import hotel.room.RoomRepository;
import hotel.user.Role;
import hotel.user.User;
import hotel.user.UserRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Бізнес-логіка бронювання номерів: створення (гостем та адміністратором), редагування,
 * поселення, виселення, скасування, «Шахматка».
 * <p>
 * Захист від подвійного бронювання (овербукінгу) реалізовано на трьох рівнях:
 * <ol>
 *   <li>песимістичне блокування рядка номера (SELECT ... FOR UPDATE) на час транзакції;</li>
 *   <li>перевірка перетину інтервалів дат запитом до БД;</li>
 *   <li>exclusion constraint у PostgreSQL як остання лінія захисту (ACID).</li>
 * </ol>
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final BookingRepository bookings;
    private final RoomRepository rooms;
    private final UserRepository users;
    private final PaymentRepository payments;
    private final BookingEventRepository eventRepository;
    private final AvailabilityService availability;
    private final PricingService pricing;
    private final BookingMapper mapper;
    private final BookingEventLogger events;
    private final NotificationService notifications;
    private final HousekeepingService housekeeping;
    private final AppProperties properties;
    private final Clock clock;

    public BookingService(BookingRepository bookings, RoomRepository rooms, UserRepository users,
                          PaymentRepository payments, BookingEventRepository eventRepository,
                          AvailabilityService availability, PricingService pricing, BookingMapper mapper,
                          BookingEventLogger events, NotificationService notifications,
                          HousekeepingService housekeeping, AppProperties properties, Clock clock) {
        this.bookings = bookings;
        this.rooms = rooms;
        this.users = users;
        this.payments = payments;
        this.eventRepository = eventRepository;
        this.availability = availability;
        this.pricing = pricing;
        this.mapper = mapper;
        this.events = events;
        this.notifications = notifications;
        this.housekeeping = housekeeping;
        this.properties = properties;
        this.clock = clock;
    }

    // =====================================================================
    //  Операції гостя
    // =====================================================================

    /** Створення бронювання гостем (UC-03, FR-06). */
    @Transactional
    public BookingDto createOnline(AuthenticatedUser me, CreateBookingRequest request) {
        User guest = users.findById(me.id()).orElseThrow(() -> ApiException.notFound("Користувача не знайдено"));
        availability.validateStay(request.checkIn(), request.checkOut(), false);
        Room room = lockBookableRoom(request.roomId(), request.guests());
        ensureAvailable(room, request.checkIn(), request.checkOut(), null);

        Booking booking = new Booking();
        booking.setCode(generateCode());
        booking.setRoom(room);
        booking.setGuest(guest);
        booking.setGuestFirstName(guest.getFirstName());
        booking.setGuestLastName(guest.getLastName());
        booking.setGuestEmail(guest.getEmail());
        booking.setGuestPhone(guest.getPhone());
        booking.setNotes(blankToNull(request.notes()));
        booking.setStatus(BookingStatus.PENDING);
        booking.setSource(BookingSource.ONLINE);
        booking.setHoldExpiresAt(clock.instant().plus(properties.booking().unpaidHold()));
        booking.setCreatedBy(guest);
        pricing.apply(booking, pricing.quote(room, request.checkIn(), request.checkOut(), request.guests()));
        bookings.saveAndFlush(booking);

        events.log(booking, "CREATED", "Бронювання створено гостем онлайн. Вартість: "
                + Formats.money(booking.getTotalAmount()), me);
        notifications.bookingCreated(booking.getId());
        log.info("Створено онлайн-бронювання {} (номер {}, {}–{})", booking.getCode(), room.getNumber(),
                booking.getCheckIn(), booking.getCheckOut());
        return mapper.toDto(booking);
    }

    @Transactional(readOnly = true)
    public List<BookingDto> listForGuest(AuthenticatedUser me) {
        return bookings.findByGuest(me.id()).stream().map(mapper::toDto).toList();
    }

    @Transactional(readOnly = true)
    public BookingDetailsDto getForGuest(AuthenticatedUser me, Long id) {
        Booking booking = findOwned(me, id);
        List<PaymentDto> paymentList = payments.findByBooking(id).stream()
                .filter(p -> p.getStatus() != Payment.Status.CANCELLED)
                .map(PaymentDto::from).toList();
        return new BookingDetailsDto(mapper.toDto(booking), paymentList, List.of());
    }

    /** Скасування бронювання гостем (FR-08). Дати одразу стають доступними для інших гостей. */
    @Transactional
    public BookingDto cancelByGuest(AuthenticatedUser me, Long id, String reason) {
        findOwned(me, id);
        Booking booking = lockBooking(id);
        if (!mapper.canGuestCancel(booking)) {
            throw ApiException.rule("CANNOT_CANCEL", "Це бронювання неможливо скасувати онлайн. Зверніться на рецепцію.");
        }
        cancel(booking, reason == null || reason.isBlank() ? "Скасовано гостем" : reason.trim(), me);
        return mapper.toDto(booking);
    }

    // =====================================================================
    //  Операції адміністратора
    // =====================================================================

    @Transactional(readOnly = true)
    public PageResponse<BookingDto> search(String search, BookingStatus status, LocalDate from, LocalDate to,
                                           Long roomId, Boolean refundRequested, int page, int size) {
        Specification<Booking> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (search != null && !search.isBlank()) {
                String term = "%" + search.trim().toLowerCase() + "%";
                p.add(cb.or(
                        cb.like(cb.lower(root.get("code")), term),
                        cb.like(cb.lower(root.get("guestLastName")), term),
                        cb.like(cb.lower(root.get("guestFirstName")), term),
                        cb.like(cb.lower(root.get("guestEmail")), term),
                        cb.like(cb.coalesce(root.get("guestPhone"), ""), term)));
            }
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                p.add(cb.greaterThan(root.get("checkOut"), from));
            }
            if (to != null) {
                p.add(cb.lessThan(root.get("checkIn"), to));
            }
            if (roomId != null) {
                p.add(cb.equal(root.get("room").get("id"), roomId));
            }
            if (Boolean.TRUE.equals(refundRequested)) {
                p.add(cb.isTrue(root.get("refundRequested")));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "checkIn").and(Sort.by(Sort.Direction.DESC, "id")));
        return PageResponse.of(bookings.findAll(spec, pageable), mapper::toDto);
    }

    @Transactional(readOnly = true)
    public BookingDetailsDto getDetails(Long id) {
        Booking booking = find(id);
        List<PaymentDto> paymentList = payments.findByBooking(id).stream().map(PaymentDto::from).toList();
        List<BookingEventDto> history = eventRepository.findByBookingIdOrderByCreatedAtAscIdAsc(id).stream()
                .map(BookingEventDto::from).toList();
        return new BookingDetailsDto(mapper.toDto(booking), paymentList, history);
    }

    /** Створення бронювання адміністратором (телефонний дзвінок, рецепція). */
    @Transactional
    public BookingDto createByAdmin(AuthenticatedUser me, AdminCreateBookingRequest request) {
        availability.validateStay(request.checkIn(), request.checkOut(), false);
        Room room = lockBookableRoom(request.roomId(), request.guests());
        ensureAvailable(room, request.checkIn(), request.checkOut(), null);

        Booking booking = new Booking();
        booking.setCode(generateCode());
        booking.setRoom(room);
        applyGuestInfo(booking, request.guest());
        booking.setNotes(blankToNull(request.notes()));
        booking.setStatus(Boolean.FALSE.equals(request.confirmed()) ? BookingStatus.PENDING : BookingStatus.CONFIRMED);
        booking.setSource(BookingSource.ADMIN);
        booking.setCreatedBy(users.getReferenceById(me.id()));
        pricing.apply(booking, pricing.quote(room, request.checkIn(), request.checkOut(), request.guests()));
        bookings.saveAndFlush(booking);

        events.log(booking, "CREATED", "Бронювання створено адміністратором. Вартість: "
                + Formats.money(booking.getTotalAmount()), me);
        notifications.bookingCreated(booking.getId());
        return mapper.toDto(booking);
    }

    /**
     * Редагування бронювання: перенесення дат, зміна номера, кількості гостей, контактних даних.
     * Вартість перераховується автоматично (UC-11). Перетин дат з іншими бронюваннями блокується.
     */
    @Transactional
    public BookingDto update(AuthenticatedUser me, Long id, AdminUpdateBookingRequest request) {
        Booking booking = lockBooking(id);
        if (!booking.getStatus().isActive()) {
            throw ApiException.rule("BOOKING_NOT_ACTIVE", "Змінювати можна лише активні бронювання");
        }
        boolean inHouse = booking.getStatus() == BookingStatus.CHECKED_IN;
        LocalDate today = LocalDate.now(clock);
        if (inHouse) {
            if (!booking.getRoom().getId().equals(request.roomId()) || !booking.getCheckIn().equals(request.checkIn())) {
                throw ApiException.rule("IN_HOUSE_CHANGE",
                        "Для гостя, що проживає, можна змінити лише дату виїзду та кількість гостей");
            }
            if (request.checkOut().isBefore(today)) {
                throw ApiException.badRequest("INVALID_DATES", "Дата виїзду не може бути в минулому");
            }
        }
        boolean keepPastCheckIn = request.checkIn().equals(booking.getCheckIn());
        availability.validateStay(request.checkIn(), request.checkOut(), inHouse || keepPastCheckIn);

        Room oldRoom = booking.getRoom();
        Room newRoom = lockRoomsForMove(oldRoom.getId(), request.roomId());
        if (!newRoom.isActive()) {
            throw ApiException.rule("ROOM_INACTIVE", "Обраний номер виведено з продажу");
        }
        if (request.guests() > newRoom.getCapacity()) {
            throw ApiException.rule("CAPACITY_EXCEEDED",
                    "Номер розрахований максимум на " + newRoom.getCapacity() + " гостей");
        }
        ensureAvailable(newRoom, request.checkIn(), request.checkOut(), booking.getId());

        List<String> changes = new ArrayList<>();
        boolean stayChanged = !booking.getCheckIn().equals(request.checkIn())
                || !booking.getCheckOut().equals(request.checkOut())
                || !oldRoom.getId().equals(newRoom.getId())
                || booking.getGuestsCount() != request.guests();
        if (!booking.getCheckIn().equals(request.checkIn()) || !booking.getCheckOut().equals(request.checkOut())) {
            changes.add("дати " + Formats.date(booking.getCheckIn()) + "–" + Formats.date(booking.getCheckOut())
                    + " → " + Formats.date(request.checkIn()) + "–" + Formats.date(request.checkOut()));
        }
        if (!oldRoom.getId().equals(newRoom.getId())) {
            changes.add("номер " + oldRoom.getNumber() + " → " + newRoom.getNumber());
        }
        if (booking.getGuestsCount() != request.guests()) {
            changes.add("гостей " + booking.getGuestsCount() + " → " + request.guests());
        }
        if (stayChanged) {
            // при зміні номера застосовується його тариф, інакше зберігається тариф на момент бронювання
            var quote = oldRoom.getId().equals(newRoom.getId())
                    ? pricing.quote(booking.getPricePerNight(), request.checkIn(), request.checkOut(), request.guests())
                    : pricing.quote(newRoom, request.checkIn(), request.checkOut(), request.guests());
            if (quote.totalAmount().compareTo(booking.getTotalAmount()) != 0) {
                changes.add("вартість " + Formats.money(booking.getTotalAmount()) + " → "
                        + Formats.money(quote.totalAmount()));
            }
            booking.setRoom(newRoom);
            pricing.apply(booking, quote);
            if (booking.getRefundable().signum() > 0) {
                booking.setRefundRequested(true);
            }
        }
        if (!sameGuest(booking, request.guest())) {
            changes.add("контактні дані гостя");
        }
        applyGuestInfo(booking, request.guest());
        booking.setNotes(blankToNull(request.notes()));
        bookings.saveAndFlush(booking);

        events.log(booking, "UPDATED", changes.isEmpty() ? "Оновлено примітки" : "Змінено: " + String.join("; ", changes), me);
        if (stayChanged) {
            notifications.bookingUpdated(booking.getId());
        }
        return mapper.toDto(booking);
    }

    /** Зміна статусу бронювання: підтвердження, поселення, виселення, скасування. */
    @Transactional
    public BookingDto applyAction(AuthenticatedUser me, Long id, StatusActionRequest request) {
        Booking booking = lockBooking(id);
        switch (request.action()) {
            case CONFIRM -> confirm(booking, me);
            case CHECK_IN -> checkIn(booking, me);
            case CHECK_OUT -> checkOut(booking, me);
            case CANCEL -> {
                if (booking.getStatus() != BookingStatus.PENDING && booking.getStatus() != BookingStatus.CONFIRMED) {
                    throw ApiException.rule("CANNOT_CANCEL", "Скасувати можна лише бронювання, за яким гість ще не заселився");
                }
                cancel(booking, request.reason() == null || request.reason().isBlank()
                        ? "Скасовано адміністратором" : request.reason().trim(), me);
            }
        }
        return mapper.toDto(booking);
    }

    private void confirm(Booking booking, AuthenticatedUser me) {
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw ApiException.rule("INVALID_STATUS", "Підтвердити можна лише бронювання, що очікує підтвердження");
        }
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setHoldExpiresAt(null);
        events.log(booking, "CONFIRMED", "Бронювання підтверджено", me);
    }

    /**
     * Поселення гостя (UC-08, FR-11). Вимагає повної оплати та готовності номера.
     */
    private void checkIn(Booking booking, AuthenticatedUser me) {
        switch (booking.getStatus()) {
            case CANCELLED -> throw ApiException.rule("BOOKING_CANCELLED", "Бронювання скасоване — поселення неможливе");
            case CHECKED_IN -> throw ApiException.rule("ALREADY_CHECKED_IN", "Гість вже заселений");
            case CHECKED_OUT -> throw ApiException.rule("ALREADY_CHECKED_OUT", "Гість вже виїхав");
            default -> {
            }
        }
        LocalDate today = LocalDate.now(clock);
        if (today.isBefore(booking.getCheckIn())) {
            throw ApiException.rule("TOO_EARLY", "Поселення можливе з дати заїзду: " + Formats.date(booking.getCheckIn()));
        }
        if (!today.isBefore(booking.getCheckOut())) {
            throw ApiException.rule("STAY_EXPIRED", "Період бронювання вже минув");
        }
        if (booking.getBalanceDue().signum() > 0) {
            throw ApiException.rule("PAYMENT_REQUIRED", "Неможливо заселити: бронювання оплачене не повністю. "
                    + "Залишок до сплати: " + Formats.money(booking.getBalanceDue()));
        }
        Room room = rooms.findByIdForUpdate(booking.getRoom().getId()).orElseThrow();
        if (room.getHousekeepingStatus() != HousekeepingStatus.CLEAN) {
            throw ApiException.rule("ROOM_NOT_READY", "Номер " + room.getNumber()
                    + " ще не готовий до заселення (стан: " + statusName(room.getHousekeepingStatus()) + ")");
        }
        boolean occupied = bookings.findInHouse().stream()
                .anyMatch(b -> b.getRoom().getId().equals(room.getId()) && !b.getId().equals(booking.getId()));
        if (occupied) {
            throw ApiException.rule("ROOM_OCCUPIED", "У номері ще проживає інший гість. Спершу оформіть його виселення.");
        }
        booking.setStatus(BookingStatus.CHECKED_IN);
        booking.setCheckedInAt(clock.instant());
        booking.setHoldExpiresAt(null);
        events.log(booking, "CHECKED_IN", "Гість заселений у номер " + room.getNumber(), me);
        log.info("Поселення за бронюванням {} у номер {}", booking.getCode(), room.getNumber());
    }

    /**
     * Виселення гостя (UC-08, FR-12). Блокується за наявності боргу; номер автоматично стає «Брудним».
     */
    private void checkOut(Booking booking, AuthenticatedUser me) {
        if (booking.getStatus() != BookingStatus.CHECKED_IN) {
            throw ApiException.rule("NOT_CHECKED_IN", "Виселити можна лише гостя, який проживає в номері");
        }
        if (booking.getBalanceDue().signum() > 0) {
            throw ApiException.rule("PAYMENT_REQUIRED", "Неможливо виселити: є неоплачений борг "
                    + Formats.money(booking.getBalanceDue()) + ". Проведіть оплату.");
        }
        booking.setStatus(BookingStatus.CHECKED_OUT);
        booking.setCheckedOutAt(clock.instant());
        if (booking.getRefundable().signum() > 0) {
            booking.setRefundRequested(true);
        }
        Room room = rooms.findByIdForUpdate(booking.getRoom().getId()).orElseThrow();
        housekeeping.changeStatus(room, HousekeepingStatus.DIRTY, CleaningType.DEPARTURE, me,
                "Виїзд гостя (бронювання " + booking.getCode() + ")");
        events.log(booking, "CHECKED_OUT", "Гість виїхав, номер " + room.getNumber() + " передано на прибирання", me);
        log.info("Виселення за бронюванням {} з номера {}", booking.getCode(), room.getNumber());
    }

    /** Скасування: звільняє дати, скасовує незавершені онлайн-оплати, фіксує потребу повернення коштів. */
    void cancel(Booking booking, String reason, AuthenticatedUser actor) {
        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(clock.instant());
        booking.setCancellationReason(reason.length() > 500 ? reason.substring(0, 500) : reason);
        booking.setHoldExpiresAt(null);
        payments.findPendingOnline(booking.getId()).forEach(p -> {
            p.setStatus(Payment.Status.CANCELLED);
            p.setFailureReason("Бронювання скасовано");
        });
        if (booking.getNetPaid().signum() > 0) {
            booking.setRefundRequested(true);
        }
        booking.recalculatePaymentStatus();
        events.log(booking, "CANCELLED", "Бронювання скасовано. Причина: " + reason
                + (booking.isRefundRequested() ? ". Очікує рішення щодо повернення коштів" : ""), actor);
        notifications.bookingCancelled(booking.getId());
    }

    /**
     * Автоматичне скасування неоплачених онлайн-бронювань після закінчення часу утримання номера.
     *
     * @return true, якщо бронювання скасовано
     */
    @Transactional
    public boolean expireIfUnpaid(Long bookingId) {
        Booking booking = lockBooking(bookingId);
        if (booking.getStatus() != BookingStatus.PENDING || booking.getSource() != BookingSource.ONLINE
                || booking.getHoldExpiresAt() == null || booking.getHoldExpiresAt().isAfter(clock.instant())
                || booking.getPaidAmount().signum() > 0) {
            return false;
        }
        cancel(booking, "Не оплачено протягом відведеного часу", null);
        return true;
    }

    // =====================================================================
    //  «Шахматка»
    // =====================================================================

    /** Дані для візуальної панелі завантаженості номерного фонду («Шахматка»). */
    @Transactional(readOnly = true)
    public ChessboardDto chessboard(LocalDate from, int days) {
        LocalDate start = from == null ? LocalDate.now(clock).minusDays(2) : from;
        int span = Math.min(Math.max(days, 7), 62);
        LocalDate end = start.plusDays(span);
        Set<Long> occupied = bookings.findInHouse().stream().map(b -> b.getRoom().getId()).collect(Collectors.toSet());
        List<Booking> periodBookings = bookings.findForPeriod(start, end);
        Set<Long> roomsWithBookings = periodBookings.stream().map(b -> b.getRoom().getId()).collect(Collectors.toSet());
        List<ChessRoom> roomList = rooms.findAllOrdered().stream()
                .filter(r -> r.isActive() || roomsWithBookings.contains(r.getId()))
                .map(r -> new ChessRoom(r.getId(), r.getNumber(), r.getName(), r.getCategory().getName(), r.getFloor(),
                        r.getCapacity(), r.getHousekeepingStatus(), occupied.contains(r.getId()), r.isActive()))
                .toList();
        List<ChessBooking> bookingList = periodBookings.stream()
                .map(b -> new ChessBooking(b.getId(), b.getCode(), b.getRoom().getId(), b.getCheckIn(), b.getCheckOut(),
                        b.getStatus(), b.getPaymentStatus(), b.getGuestFullName(), b.getGuestsCount(),
                        b.getTotalAmount(), b.getBalanceDue()))
                .toList();
        return new ChessboardDto(start, end, LocalDate.now(clock), roomList, bookingList);
    }

    // =====================================================================
    //  Допоміжні методи
    // =====================================================================

    Booking lockBooking(Long id) {
        return bookings.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Бронювання не знайдено"));
    }

    private Booking find(Long id) {
        return bookings.findById(id).orElseThrow(() -> ApiException.notFound("Бронювання не знайдено"));
    }

    private Booking findOwned(AuthenticatedUser me, Long id) {
        Booking booking = find(id);
        if (booking.getGuest() == null || !booking.getGuest().getId().equals(me.id())) {
            // не розкриваємо факт існування чужого бронювання
            throw ApiException.notFound("Бронювання не знайдено");
        }
        return booking;
    }

    private Room lockBookableRoom(Long roomId, int guests) {
        Room room = rooms.findByIdForUpdate(roomId).orElseThrow(() -> ApiException.notFound("Номер не знайдено"));
        if (!room.isActive()) {
            throw ApiException.rule("ROOM_INACTIVE", "Номер недоступний для бронювання");
        }
        if (room.getHousekeepingStatus() == HousekeepingStatus.OUT_OF_ORDER) {
            throw ApiException.rule("ROOM_OUT_OF_ORDER", "Номер тимчасово не працює");
        }
        if (guests > room.getCapacity()) {
            throw ApiException.rule("CAPACITY_EXCEEDED", "Номер розрахований максимум на " + room.getCapacity() + " гостей");
        }
        return room;
    }

    /** Блокує номери в порядку зростання id (запобігає взаємоблокуванню транзакцій). */
    private Room lockRoomsForMove(Long currentRoomId, Long targetRoomId) {
        if (currentRoomId.equals(targetRoomId)) {
            return rooms.findByIdForUpdate(targetRoomId).orElseThrow();
        }
        Long first = Math.min(currentRoomId, targetRoomId);
        Long second = Math.max(currentRoomId, targetRoomId);
        Room a = rooms.findByIdForUpdate(first).orElseThrow(() -> ApiException.notFound("Номер не знайдено"));
        Room b = rooms.findByIdForUpdate(second).orElseThrow(() -> ApiException.notFound("Номер не знайдено"));
        return a.getId().equals(targetRoomId) ? a : b;
    }

    private void ensureAvailable(Room room, LocalDate checkIn, LocalDate checkOut, Long excludeBookingId) {
        if (bookings.existsOverlap(room.getId(), checkIn, checkOut, excludeBookingId, BookingStatus.ACTIVE)) {
            throw ApiException.conflict("ROOM_NOT_AVAILABLE",
                    "Номер " + room.getNumber() + " вже заброньовано на обрані дати. Оберіть інші дати або номер.");
        }
    }

    private void applyGuestInfo(Booking booking, GuestInfo guest) {
        String email = ValidationRules.normalizeEmail(guest.email());
        booking.setGuestFirstName(guest.firstName().trim());
        booking.setGuestLastName(guest.lastName().trim());
        booking.setGuestEmail(email);
        booking.setGuestPhone(ValidationRules.normalizePhone(guest.phone()));
        // прив'язка до облікового запису гостя, якщо такий існує (бронювання з'явиться в його кабінеті)
        users.findByEmail(email).filter(u -> u.getRole() == Role.GUEST).ifPresentOrElse(
                booking::setGuest,
                () -> {
                    if (booking.getGuest() != null && !booking.getGuest().getEmail().equalsIgnoreCase(email)) {
                        booking.setGuest(null);
                    }
                });
    }

    private static boolean sameGuest(Booking b, GuestInfo g) {
        return Objects.equals(b.getGuestFirstName(), g.firstName().trim())
                && Objects.equals(b.getGuestLastName(), g.lastName().trim())
                && Objects.equals(b.getGuestEmail(), ValidationRules.normalizeEmail(g.email()))
                && Objects.equals(b.getGuestPhone(), ValidationRules.normalizePhone(g.phone()));
    }

    private String generateCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            String code = Tokens.randomCode(8);
            if (!bookings.existsByCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Не вдалося згенерувати унікальний код бронювання");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static String statusName(HousekeepingStatus status) {
        return switch (status) {
            case CLEAN -> "Чистий";
            case DIRTY -> "Брудний";
            case IN_PROGRESS -> "Прибирається";
            case INSPECTION -> "На перевірці";
            case OUT_OF_ORDER -> "Не працює";
        };
    }

    /** Ідентифікатори прострочених неоплачених бронювань (для планувальника). */
    @Transactional(readOnly = true)
    public List<Long> findExpiredHoldIds() {
        return bookings.findExpiredHolds(Instant.now(clock)).stream().map(Booking::getId).toList();
    }
}

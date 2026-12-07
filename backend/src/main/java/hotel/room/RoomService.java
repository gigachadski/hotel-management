package hotel.room;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import hotel.booking.BookingRepository;
import hotel.booking.BookingStatus;
import hotel.common.ApiException;
import hotel.common.FileStorageService;
import hotel.room.RoomDtos.BusyPeriod;
import hotel.room.RoomDtos.CategoryDto;
import hotel.room.RoomDtos.CategoryRequest;
import hotel.room.RoomDtos.RoomDto;
import hotel.room.RoomDtos.RoomRequest;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Керування номерним фондом (UC-07, FR-10): номери, категорії, фотографії.
 */
@Service
public class RoomService {

    private static final Logger log = LoggerFactory.getLogger(RoomService.class);
    private static final String PHOTO_DIR = "rooms";
    private static final int MAX_PHOTOS = 12;

    private final RoomRepository rooms;
    private final RoomCategoryRepository categories;
    private final RoomPhotoRepository photos;
    private final BookingRepository bookings;
    private final FileStorageService storage;
    private final Clock clock;

    public RoomService(RoomRepository rooms, RoomCategoryRepository categories, RoomPhotoRepository photos,
                       BookingRepository bookings, FileStorageService storage, Clock clock) {
        this.rooms = rooms;
        this.categories = categories;
        this.photos = photos;
        this.bookings = bookings;
        this.storage = storage;
        this.clock = clock;
    }

    // ---------- Публічний перегляд ----------

    @Transactional(readOnly = true)
    public RoomDto getPublic(Long id) {
        Room room = find(id);
        if (!room.isActive()) {
            throw ApiException.notFound("Номер не знайдено");
        }
        return RoomDto.publicView(room);
    }

    /** Зайняті періоди номера (для відображення в календарі вибору дат). */
    @Transactional(readOnly = true)
    public List<BusyPeriod> busyPeriods(Long id, LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.now(clock) : from;
        LocalDate end = to == null || !to.isAfter(start) ? start.plusDays(120) : to;
        return bookings.findForPeriod(start, end).stream()
                .filter(b -> b.getRoom().getId().equals(id) && b.getStatus().isActive())
                .map(b -> new BusyPeriod(b.getCheckIn(), b.getCheckOut()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryDto> categories() {
        return categories.findAllOrdered().stream().map(CategoryDto::from).toList();
    }

    // ---------- Адміністрування номерів ----------

    @Transactional(readOnly = true)
    public List<RoomDto> listForStaff() {
        Set<Long> occupied = bookings.findInHouse().stream().map(b -> b.getRoom().getId()).collect(Collectors.toSet());
        return rooms.findAllOrdered().stream().map(r -> RoomDto.staffView(r, occupied.contains(r.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public RoomDto getForStaff(Long id) {
        Room room = find(id);
        boolean occupied = bookings.findInHouse().stream().anyMatch(b -> b.getRoom().getId().equals(id));
        return RoomDto.staffView(room, occupied);
    }

    @Transactional
    public RoomDto create(RoomRequest request) {
        if (rooms.existsByNumber(request.number().trim(), null)) {
            throw ApiException.conflict("ROOM_NUMBER_TAKEN", "Номер «" + request.number() + "» вже існує");
        }
        Room room = new Room();
        apply(room, request);
        rooms.save(room);
        log.info("Створено номер {}", room.getNumber());
        return RoomDto.staffView(room, false);
    }

    @Transactional
    public RoomDto update(Long id, RoomRequest request) {
        Room room = find(id);
        if (rooms.existsByNumber(request.number().trim(), id)) {
            throw ApiException.conflict("ROOM_NUMBER_TAKEN", "Номер «" + request.number() + "» вже існує");
        }
        if (Boolean.FALSE.equals(request.active()) && room.isActive() && hasActiveBookings(id)) {
            throw ApiException.rule("ROOM_HAS_BOOKINGS",
                    "Неможливо вивести номер з продажу: існують активні бронювання. Спершу перенесіть або скасуйте їх.");
        }
        apply(room, request);
        return getForStaff(id);
    }

    /**
     * Видалення номера. Номер з історією бронювань не видаляється фізично (для збереження звітності),
     * а виводиться з продажу.
     */
    @Transactional
    public void delete(Long id) {
        Room room = find(id);
        if (hasActiveBookings(id)) {
            throw ApiException.rule("ROOM_HAS_BOOKINGS",
                    "Неможливо видалити номер: існують поточні або майбутні бронювання");
        }
        if (bookings.existsByRoomId(id)) {
            room.setActive(false);
            log.info("Номер {} виведено з продажу (має історію бронювань)", room.getNumber());
            return;
        }
        room.getPhotos().forEach(p -> storage.delete(PHOTO_DIR, p.getFileName()));
        rooms.delete(room);
        log.info("Номер {} видалено", room.getNumber());
    }

    @Transactional
    public RoomDto addPhotos(Long id, List<MultipartFile> files) {
        Room room = find(id);
        if (files == null || files.isEmpty()) {
            throw ApiException.badRequest("NO_FILES", "Оберіть файли для завантаження");
        }
        if (room.getPhotos().size() + files.size() > MAX_PHOTOS) {
            throw ApiException.rule("TOO_MANY_PHOTOS", "Максимум " + MAX_PHOTOS + " фотографій на номер");
        }
        int order = room.getPhotos().stream().mapToInt(RoomPhoto::getSortOrder).max().orElse(-1) + 1;
        for (MultipartFile file : files) {
            String name = storage.storeImage(file, PHOTO_DIR);
            room.getPhotos().add(new RoomPhoto(room, name, order++));
        }
        return getForStaff(id);
    }

    @Transactional
    public RoomDto deletePhoto(Long roomId, Long photoId) {
        Room room = find(roomId);
        RoomPhoto photo = room.getPhotos().stream().filter(p -> p.getId().equals(photoId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Фото не знайдено"));
        room.getPhotos().remove(photo);
        storage.delete(PHOTO_DIR, photo.getFileName());
        return getForStaff(roomId);
    }

    /** Робить фото головним (першим у галереї). */
    @Transactional
    public RoomDto makeCover(Long roomId, Long photoId) {
        Room room = find(roomId);
        int order = 1;
        for (RoomPhoto p : room.getPhotos()) {
            p.setSortOrder(p.getId().equals(photoId) ? 0 : order++);
        }
        photos.flush();
        return getForStaff(roomId);
    }

    // ---------- Категорії ----------

    @Transactional
    public CategoryDto createCategory(CategoryRequest request) {
        if (categories.existsByName(request.name().trim(), null)) {
            throw ApiException.conflict("CATEGORY_EXISTS", "Категорія з такою назвою вже існує");
        }
        RoomCategory category = new RoomCategory(request.name().trim(), blankToNull(request.description()),
                request.sortOrder());
        categories.save(category);
        return CategoryDto.from(category);
    }

    @Transactional
    public CategoryDto updateCategory(Long id, CategoryRequest request) {
        RoomCategory category = categories.findById(id).orElseThrow(() -> ApiException.notFound("Категорію не знайдено"));
        if (categories.existsByName(request.name().trim(), id)) {
            throw ApiException.conflict("CATEGORY_EXISTS", "Категорія з такою назвою вже існує");
        }
        category.setName(request.name().trim());
        category.setDescription(blankToNull(request.description()));
        category.setSortOrder(request.sortOrder());
        return CategoryDto.from(category);
    }

    @Transactional
    public void deleteCategory(Long id) {
        RoomCategory category = categories.findById(id).orElseThrow(() -> ApiException.notFound("Категорію не знайдено"));
        if (rooms.countByCategoryId(id) > 0) {
            throw ApiException.rule("CATEGORY_IN_USE", "Неможливо видалити категорію, до якої належать номери");
        }
        categories.delete(category);
    }

    // ---------- Допоміжні ----------

    private void apply(Room room, RoomRequest request) {
        RoomCategory category = categories.findById(request.categoryId())
                .orElseThrow(() -> ApiException.badRequest("CATEGORY_NOT_FOUND", "Категорію не знайдено"));
        room.setNumber(request.number().trim());
        room.setName(request.name().trim());
        room.setCategory(category);
        room.setFloor(request.floor());
        room.setCapacity(request.capacity());
        room.setBeds(request.beds());
        room.setAreaSqm(request.areaSqm());
        room.setPricePerNight(request.pricePerNight());
        room.setDescription(blankToNull(request.description()));
        room.setAmenityList(request.amenities());
        if (request.active() != null) {
            room.setActive(request.active());
        }
    }

    private boolean hasActiveBookings(Long roomId) {
        return bookings.countActiveForRoom(roomId, LocalDate.now(clock), BookingStatus.ACTIVE) > 0;
    }

    private Room find(Long id) {
        return rooms.findById(id).orElseThrow(() -> ApiException.notFound("Номер не знайдено"));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

package hotel.room;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import hotel.auth.AuthenticatedUser;
import hotel.housekeeping.HousekeepingService;
import hotel.housekeeping.HousekeepingService.LogDto;
import hotel.room.RoomDtos.CategoryDto;
import hotel.room.RoomDtos.CategoryRequest;
import hotel.room.RoomDtos.HousekeepingUpdateRequest;
import hotel.room.RoomDtos.InspectionRequest;
import hotel.room.RoomDtos.RoomDto;
import hotel.room.RoomDtos.RoomRequest;

import java.util.List;

/**
 * Керування номерним фондом і станом номерів (лише для адміністратора).
 */
@RestController
@RequestMapping("/api/admin")
public class AdminRoomController {

    private final RoomService roomService;
    private final HousekeepingService housekeepingService;

    public AdminRoomController(RoomService roomService, HousekeepingService housekeepingService) {
        this.roomService = roomService;
        this.housekeepingService = housekeepingService;
    }

    @GetMapping("/rooms")
    public List<RoomDto> list() {
        return roomService.listForStaff();
    }

    @GetMapping("/rooms/{id}")
    public RoomDto get(@PathVariable Long id) {
        return roomService.getForStaff(id);
    }

    @PostMapping("/rooms")
    @ResponseStatus(HttpStatus.CREATED)
    public RoomDto create(@Valid @RequestBody RoomRequest request) {
        return roomService.create(request);
    }

    @PutMapping("/rooms/{id}")
    public RoomDto update(@PathVariable Long id, @Valid @RequestBody RoomRequest request) {
        return roomService.update(id, request);
    }

    @DeleteMapping("/rooms/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        roomService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/rooms/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RoomDto uploadPhotos(@PathVariable Long id, @RequestPart("files") List<MultipartFile> files) {
        return roomService.addPhotos(id, files);
    }

    @DeleteMapping("/rooms/{id}/photos/{photoId}")
    public RoomDto deletePhoto(@PathVariable Long id, @PathVariable Long photoId) {
        return roomService.deletePhoto(id, photoId);
    }

    @PostMapping("/rooms/{id}/photos/{photoId}/cover")
    public RoomDto makeCover(@PathVariable Long id, @PathVariable Long photoId) {
        return roomService.makeCover(id, photoId);
    }

    /** Ручна зміна стану номера (Чистий / Брудний / На перевірці / Не працює). */
    @PostMapping("/rooms/{id}/housekeeping")
    public RoomDto setHousekeeping(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                                   @Valid @RequestBody HousekeepingUpdateRequest request) {
        housekeepingService.setStatus(me, id, request.status(), request.note());
        return roomService.getForStaff(id);
    }

    /** Перевірка якості прибирання: прийняти (номер стає доступним) або повернути на повторне прибирання. */
    @PostMapping("/rooms/{id}/inspection")
    public RoomDto inspect(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                           @Valid @RequestBody InspectionRequest request) {
        housekeepingService.inspect(me, id, request.approved(), request.note());
        return roomService.getForStaff(id);
    }

    @GetMapping("/housekeeping/log")
    public List<LogDto> housekeepingLog(@RequestParam(required = false) Long roomId,
                                        @RequestParam(defaultValue = "50") int limit) {
        return housekeepingService.history(roomId, limit);
    }

    // ---------- Категорії ----------

    @GetMapping("/categories")
    public List<CategoryDto> categories() {
        return roomService.categories();
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryDto createCategory(@Valid @RequestBody CategoryRequest request) {
        return roomService.createCategory(request);
    }

    @PutMapping("/categories/{id}")
    public CategoryDto updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
        return roomService.updateCategory(id, request);
    }

    @DeleteMapping("/categories/{id}")
    public ResponseEntity<Void> deleteCategory(@PathVariable Long id) {
        roomService.deleteCategory(id);
        return ResponseEntity.noContent().build();
    }
}

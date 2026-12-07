package hotel.housekeeping;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import hotel.auth.AuthenticatedUser;
import hotel.housekeeping.HousekeepingService.TaskListDto;

/**
 * API інтерфейсу покоївки (мобільна версія): список завдань та зміна статусу прибирання.
 */
@RestController
@RequestMapping("/api/housekeeping")
public class HousekeepingController {

    private final HousekeepingService housekeepingService;

    public HousekeepingController(HousekeepingService housekeepingService) {
        this.housekeepingService = housekeepingService;
    }

    @GetMapping("/tasks")
    public TaskListDto tasks() {
        return housekeepingService.tasks();
    }

    @PostMapping("/rooms/{roomId}/start")
    public TaskListDto start(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long roomId) {
        housekeepingService.start(me, roomId);
        return housekeepingService.tasks();
    }

    /** Відмітка «Прибрано» — номер стає «Чистим» (або «На перевірці», якщо увімкнено перевірку). */
    @PostMapping("/rooms/{roomId}/complete")
    public TaskListDto complete(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long roomId) {
        housekeepingService.complete(me, roomId);
        return housekeepingService.tasks();
    }
}

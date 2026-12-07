package hotel.user;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import hotel.auth.AuthDtos.MessageResponse;
import hotel.auth.AuthenticatedUser;
import hotel.auth.SessionService;
import hotel.user.UserDtos.ChangePasswordRequest;
import hotel.user.UserDtos.ProfileUpdateRequest;
import hotel.user.UserDtos.SessionDto;

import java.util.List;
import java.util.UUID;

/**
 * Особистий кабінет: профіль, зміна пароля, керування сесіями на пристроях (ТЗ 4.1.2.3).
 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final UserService userService;
    private final SessionService sessionService;

    public ProfileController(UserService userService, SessionService sessionService) {
        this.userService = userService;
        this.sessionService = sessionService;
    }

    @GetMapping
    public UserDto get(@AuthenticationPrincipal AuthenticatedUser me) {
        return userService.getDto(me.id());
    }

    @PutMapping
    public UserDto update(@AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody ProfileUpdateRequest request) {
        return userService.updateProfile(me.id(), request);
    }

    @PostMapping("/password")
    public MessageResponse changePassword(@AuthenticationPrincipal AuthenticatedUser me,
                                          @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(me.id(), me.sessionId(), request.currentPassword(), request.newPassword());
        return new MessageResponse("Пароль змінено. Сесії на інших пристроях завершено.");
    }

    @GetMapping("/sessions")
    public List<SessionDto> sessions(@AuthenticationPrincipal AuthenticatedUser me) {
        return userService.sessions(me.id(), me.sessionId());
    }

    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> revokeSession(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id) {
        sessionService.revokeOwned(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    /** Завершення усіх сесій на інших пристроях (ТЗ 4.1.2.3.3). */
    @PostMapping("/sessions/revoke-others")
    public MessageResponse revokeOthers(@AuthenticationPrincipal AuthenticatedUser me) {
        int count = sessionService.revokeAll(me.id(), me.sessionId());
        return new MessageResponse("Завершено сесій на інших пристроях: " + count);
    }
}

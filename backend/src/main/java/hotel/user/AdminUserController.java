package hotel.user;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import hotel.auth.AuthDtos.MessageResponse;
import hotel.auth.AuthenticatedUser;
import hotel.common.PageResponse;
import hotel.user.UserDtos.AdminUpdateUserRequest;
import hotel.user.UserDtos.BlockRequest;
import hotel.user.UserDtos.ChangeRoleRequest;
import hotel.user.UserDtos.CreateUserRequest;

/**
 * Керування користувачами та персоналом (лише для адміністратора).
 */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final UserService userService;

    public AdminUserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public PageResponse<UserDto> search(@RequestParam(required = false) String search,
                                        @RequestParam(required = false) Role role,
                                        @RequestParam(required = false) Boolean blocked,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return userService.search(search, role, blocked, page, size);
    }

    @GetMapping("/{id}")
    public UserDto get(@PathVariable Long id) {
        return userService.getDto(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto create(@Valid @RequestBody CreateUserRequest request) {
        return userService.create(request);
    }

    @PutMapping("/{id}")
    public UserDto update(@PathVariable Long id, @Valid @RequestBody AdminUpdateUserRequest request) {
        return userService.update(id, request);
    }

    @PatchMapping("/{id}/role")
    public UserDto changeRole(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                              @Valid @RequestBody ChangeRoleRequest request) {
        return userService.changeRole(me.id(), id, request.role());
    }

    @PostMapping("/{id}/block")
    public UserDto block(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long id,
                         @Valid @RequestBody(required = false) BlockRequest request) {
        return userService.block(me.id(), id, request == null ? null : request.reason());
    }

    @PostMapping("/{id}/unblock")
    public UserDto unblock(@PathVariable Long id) {
        return userService.unblock(id);
    }

    @PostMapping("/{id}/reset-mfa")
    public UserDto resetMfa(@PathVariable Long id) {
        return userService.resetMfa(id);
    }

    @PostMapping("/{id}/revoke-sessions")
    public MessageResponse revokeSessions(@PathVariable Long id) {
        return new MessageResponse("Завершено сесій: " + userService.revokeSessions(id));
    }
}

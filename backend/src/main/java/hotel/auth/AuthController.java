package hotel.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import hotel.auth.AuthDtos.AuthResponse;
import hotel.auth.AuthDtos.ForgotPasswordRequest;
import hotel.auth.AuthDtos.LoginRequest;
import hotel.auth.AuthDtos.MessageResponse;
import hotel.auth.AuthDtos.MfaRequest;
import hotel.auth.AuthDtos.RegisterRequest;
import hotel.auth.AuthDtos.ResetPasswordRequest;
import hotel.common.ApiException;
import hotel.config.AppProperties;
import hotel.user.UserDto;
import hotel.user.UserService;

import java.time.Duration;

/**
 * REST API автентифікації. Refresh-токен передається лише у HttpOnly cookie (недоступний для JavaScript,
 * що захищає від викрадення через XSS), access-токен — у тілі відповіді.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public static final String REFRESH_COOKIE = "hotel_rt";

    private final AuthService authService;
    private final UserService userService;
    private final AppProperties properties;

    public AuthController(AuthService authService, UserService userService, AppProperties properties) {
        this.authService = authService;
        this.userService = userService;
        this.properties = properties;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        return respond(HttpStatus.CREATED, authService.register(request, client(http)));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return respond(HttpStatus.OK, authService.login(request, client(http)));
    }

    @PostMapping("/login/mfa")
    public ResponseEntity<AuthResponse> loginMfa(@Valid @RequestBody MfaRequest request, HttpServletRequest http) {
        return respond(HttpStatus.OK, authService.verifyMfa(request, client(http)));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        try {
            return respond(HttpStatus.OK, authService.refresh(refreshToken));
        } catch (ApiException e) {
            // недійсну cookie видаляємо, щоб клієнт не повторював запит
            return ResponseEntity.status(e.getStatus())
                    .header(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO).toString())
                    .body(null);
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthenticatedUser current,
                                       @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        authService.logout(current, refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO).toString())
                .build();
    }

    @GetMapping("/me")
    public UserDto me(@AuthenticationPrincipal AuthenticatedUser current) {
        if (current == null) {
            throw ApiException.unauthorized("UNAUTHORIZED", "Потрібна авторизація");
        }
        return userService.getDto(current.id());
    }

    @PostMapping("/password/forgot")
    public MessageResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request.email());
        return new MessageResponse("Якщо обліковий запис з такою адресою існує, ми надіслали на неї інструкції "
                + "для відновлення пароля.");
    }

    @PostMapping("/password/reset")
    public MessageResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request.token(), request.newPassword());
        return new MessageResponse("Пароль успішно змінено. Тепер ви можете увійти з новим паролем.");
    }

    private ResponseEntity<AuthResponse> respond(HttpStatus status, AuthService.AuthResult result) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status);
        if (result.refreshToken() != null) {
            builder.header(HttpHeaders.SET_COOKIE,
                    refreshCookie(result.refreshToken(), properties.security().refreshTokenTtl()).toString());
        }
        return builder.body(result.response());
    }

    private ResponseCookie refreshCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(properties.security().cookieSecure())
                .sameSite("Strict")
                .path("/api/auth")
                .maxAge(maxAge)
                .build();
    }

    private static AuthService.ClientInfo client(HttpServletRequest request) {
        return new AuthService.ClientInfo(request.getHeader(HttpHeaders.USER_AGENT), request.getRemoteAddr());
    }
}

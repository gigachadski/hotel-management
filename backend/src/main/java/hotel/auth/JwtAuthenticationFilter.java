package hotel.auth;

import com.nimbusds.jwt.JWTClaimsSet;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import hotel.user.User;

import java.io.IOException;
import java.text.ParseException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Автентифікація запитів за JWT із заголовка {@code Authorization: Bearer ...}.
 * <p>
 * Крім перевірки підпису і терміну дії, фільтр перевіряє, що сесія не була завершена
 * (вихід, «завершити усі сесії») і користувача не заблоковано — тому відкликання доступу діє миттєво.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final SessionService sessionService;

    public JwtAuthenticationFilter(JwtService jwtService, SessionService sessionService) {
        this.jwtService = jwtService;
        this.sessionService = sessionService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            authenticate(header.substring(7).trim());
        }
        chain.doFilter(request, response);
    }

    private void authenticate(String token) {
        Optional<JWTClaimsSet> claims = jwtService.verify(token, JwtService.TYPE_ACCESS);
        if (claims.isEmpty()) {
            return;
        }
        try {
            UUID sessionId = UUID.fromString(claims.get().getStringClaim("sid"));
            sessionService.findActive(sessionId).ifPresent(session -> {
                User user = session.getUser();
                if (user.isBlocked() || !String.valueOf(user.getId()).equals(claims.get().getSubject())) {
                    return;
                }
                AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getEmail(),
                        user.getFullName(), user.getRole(), sessionId);
                var authentication = new UsernamePasswordAuthenticationToken(principal, null,
                        List.of(new SimpleGrantedAuthority(user.getRole().authority())));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            });
        } catch (ParseException | IllegalArgumentException | NullPointerException e) {
            // недійсний токен — запит обробляється як анонімний
        }
    }
}

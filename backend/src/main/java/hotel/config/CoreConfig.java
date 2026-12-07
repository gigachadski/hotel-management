package hotel.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Базові біни застосунку.
 */
@Configuration
public class CoreConfig {

    /**
     * Годинник у часовому поясі готелю. Усі «бізнесові» дати (сьогодні, заїзд, виїзд)
     * обчислюються відносно нього, що також спрощує тестування.
     */
    @Bean
    public Clock clock(AppProperties properties) {
        return Clock.system(ZoneId.of(properties.hotel().timezone()));
    }

    /**
     * Паролі зберігаються лише у вигляді BCrypt-хешу з індивідуальною сіллю
     * (стійкий до перебору адаптивний алгоритм).
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(11);
    }

    /**
     * Автентифікація виконується власним сервісом (AuthService), тому стандартний
     * in-memory користувач Spring Security не потрібен.
     */
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(username);
        };
    }
}

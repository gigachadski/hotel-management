package hotel;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Точка входу вебзастосунку підтримки діяльності роботи готелю.
 * <p>
 * Застосунок побудовано за монолітною клієнт-серверною архітектурою: Spring Boot надає REST API,
 * а зібраний React SPA роздається як статичний ресурс із цього ж сервера.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
@EnableAsync
public class HotelApplication {

    public static void main(String[] args) {
        // Дозволяє Hibernate (через Byte Buddy) працювати на новіших JDK, ніж офіційно підтримувані.
        if (System.getProperty("net.bytebuddy.experimental") == null) {
            System.setProperty("net.bytebuddy.experimental", "true");
        }
        SpringApplication.run(HotelApplication.class, args);
    }
}

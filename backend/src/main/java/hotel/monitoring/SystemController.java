package hotel.monitoring;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import hotel.auth.AuthDtos.MessageResponse;
import hotel.auth.AuthenticatedUser;
import hotel.config.AppProperties;
import hotel.notification.MailService;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Моніторинг стану серверного середовища та продуктивності API (для адміністратора).
 */
@RestController
@RequestMapping("/api/admin/system")
public class SystemController {

    private final RequestMetrics metrics;
    private final ErrorLog errorLog;
    private final JdbcClient jdbc;
    private final AppProperties properties;
    private final MailService mail;

    public SystemController(RequestMetrics metrics, ErrorLog errorLog, JdbcClient jdbc, AppProperties properties,
                            MailService mail) {
        this.metrics = metrics;
        this.errorLog = errorLog;
        this.jdbc = jdbc;
        this.properties = properties;
        this.mail = mail;
    }

    public record SystemStatus(String status, Instant serverTime, long uptimeSeconds, String javaVersion,
                               String osName, int processors, double systemLoad,
                               long heapUsedMb, long heapMaxMb, long diskFreeMb, long diskTotalMb,
                               boolean databaseUp, long databaseLatencyMs, String databaseVersion,
                               String mailMode, MailService.SmtpStatus smtp, boolean embeddedDatabase,
                               long totalRequests, long clientErrors, long serverErrors, double avgResponseMs,
                               List<RequestMetrics.EndpointSnapshot> slowestEndpoints,
                               List<ErrorLog.Entry> recentErrors) {
    }

    @GetMapping
    public SystemStatus status() {
        Runtime runtime = Runtime.getRuntime();
        OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
        File disk = new File(".").getAbsoluteFile();

        boolean dbUp;
        long dbLatency;
        String dbVersion;
        long start = System.nanoTime();
        try {
            dbVersion = jdbc.sql("SELECT version()").query(String.class).single();
            dbUp = true;
        } catch (Exception e) {
            dbVersion = e.getMessage();
            dbUp = false;
        }
        dbLatency = (System.nanoTime() - start) / 1_000_000;

        long used = runtime.totalMemory() - runtime.freeMemory();
        return new SystemStatus(dbUp ? "UP" : "DEGRADED", Instant.now(),
                Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime()).toSeconds(),
                System.getProperty("java.version"), os.getName() + " " + os.getVersion(), os.getAvailableProcessors(),
                os.getSystemLoadAverage(), used / 1024 / 1024, runtime.maxMemory() / 1024 / 1024,
                disk.getUsableSpace() / 1024 / 1024, disk.getTotalSpace() / 1024 / 1024,
                dbUp, dbLatency, dbVersion != null && dbVersion.length() > 80 ? dbVersion.substring(0, 80) : dbVersion,
                properties.mail().mode(), mail.smtpStatus(), properties.embeddedDb().enabled(),
                metrics.totalRequests(), metrics.totalClientErrors(), metrics.totalServerErrors(),
                Math.round(metrics.overallAverageMs() * 10) / 10.0,
                metrics.topEndpoints(10), errorLog.recent(20));
    }

    /** Тестовий лист на адресу поточного адміністратора — перевірка налаштувань пошти. */
    @PostMapping("/test-email")
    public MessageResponse testEmail(@AuthenticationPrincipal AuthenticatedUser me) {
        return new MessageResponse(mail.sendTest(me.email()));
    }
}

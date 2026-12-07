package hotel.notification;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import hotel.common.ApiException;
import hotel.config.AppProperties;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Відправлення електронних листів (UC-12, FR-16).
 * <p>
 * Режими роботи ({@code app.mail.mode}):
 * <ul>
 *   <li>{@code smtp} — надсилання через SMTP-сервер (spring.mail.*);</li>
 *   <li>{@code file} — збереження листів як HTML-файлів у теці outbox (зручно для розробки та демонстрації);</li>
 *   <li>{@code log} — лише запис у журнал.</li>
 * </ul>
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final ObjectProvider<JavaMailSender> mailSender;
    private final AppProperties properties;

    /** Результат останньої перевірки з'єднання з SMTP-сервером (для сторінки «Стан системи»). */
    public record SmtpStatus(String server, Boolean connected, String error, Instant checkedAt) {
    }

    private volatile SmtpStatus smtpStatus = new SmtpStatus(null, null, null, null);

    public MailService(ObjectProvider<JavaMailSender> mailSender, AppProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    public void send(String to, String subject, String html) {
        String mode = properties.mail().mode() == null ? "log" : properties.mail().mode().toLowerCase();
        switch (mode) {
            case "smtp" -> sendSmtp(to, subject, html);
            case "file" -> saveToOutbox(to, subject, html);
            default -> log.info("Лист для {}: «{}» (режим log, лист не надсилається)", to, subject);
        }
    }

    private void sendSmtp(String to, String subject, String html) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("SMTP не налаштовано, лист «{}» збережено у outbox", subject);
            saveToOutbox(to, subject, html);
            return;
        }
        try {
            deliver(sender, to, subject, html);
        } catch (Exception e) {
            log.error("Не вдалося надіслати лист «{}» на {}: {}", subject, to, e.getMessage(), e);
            saveToOutbox(to, subject, html);
        }
    }

    private void deliver(JavaMailSender sender, String to, String subject, String html) throws MessagingException,
            UnsupportedEncodingException {
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
        InternetAddress from = parseFrom(properties.mail().from());
        if (from.getAddress().isBlank() && sender instanceof JavaMailSenderImpl impl && impl.getUsername() != null) {
            // адресу відправника не задано — використовуємо обліковий запис SMTP (для Gmail це обов'язково)
            from = new InternetAddress(impl.getUsername(), from.getPersonal(), "UTF-8");
        }
        helper.setFrom(from);
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(html, true);
        sender.send(message);
        log.info("Лист «{}» надіслано на {}", subject, to);
    }

    /**
     * Тестовий лист з панелі адміністратора: надсилається одразу, а помилка SMTP повертається адміністратору
     * (на відміну від звичайних сповіщень, які у разі збою зберігаються в outbox).
     */
    public String sendTest(String to) {
        String subject = "Тестовий лист — " + properties.hotel().name();
        String html = "<p>Вітаємо!</p><p>Це тестовий лист із панелі керування «" + properties.hotel().name()
                + "». Якщо ви його отримали, надсилання пошти налаштовано правильно.</p>";
        if (!"smtp".equalsIgnoreCase(properties.mail().mode())) {
            saveToOutbox(to, subject, html);
            return "Пошта працює в режимі «" + properties.mail().mode() + "»: лист збережено у теку "
                    + properties.mail().outboxDir() + ". Щоб надсилати справжні листи, задайте MAIL_MODE=smtp.";
        }
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            throw ApiException.unavailable("MAIL_NOT_CONFIGURED", "SMTP-сервер не налаштовано (MAIL_HOST)");
        }
        try {
            deliver(sender, to, subject, html);
            smtpStatus = new SmtpStatus(serverOf(sender), true, null, Instant.now());
            return "Тестовий лист надіслано на " + to + ". Перевірте пошту, зокрема папку «Спам».";
        } catch (Exception e) {
            String reason = rootMessage(e);
            smtpStatus = new SmtpStatus(serverOf(sender), false, reason, Instant.now());
            log.warn("Тестовий лист не надіслано: {}", reason);
            throw ApiException.unavailable("MAIL_SEND_FAILED", "Не вдалося надіслати лист: " + reason);
        }
    }

    public SmtpStatus smtpStatus() {
        return smtpStatus;
    }

    /** Під час запуску в режимі smtp перевіряємо підключення й автентифікацію, щоб помилку було видно одразу. */
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void checkSmtpOnStartup() {
        if (!"smtp".equalsIgnoreCase(properties.mail().mode())
                || !(mailSender.getIfAvailable() instanceof JavaMailSenderImpl sender)) {
            return;
        }
        try {
            sender.testConnection();
            smtpStatus = new SmtpStatus(serverOf(sender), true, null, Instant.now());
            log.info("SMTP-сервер {} доступний, автентифікація успішна", serverOf(sender));
        } catch (Exception e) {
            smtpStatus = new SmtpStatus(serverOf(sender), false, rootMessage(e), Instant.now());
            log.error("SMTP-сервер {} недоступний: {}. Листи зберігатимуться у outbox", serverOf(sender), rootMessage(e));
        }
    }

    private static String serverOf(JavaMailSender sender) {
        return sender instanceof JavaMailSenderImpl impl ? impl.getHost() + ":" + impl.getPort() : null;
    }

    private static String rootMessage(Throwable e) {
        Throwable root = e;
        boolean authFailed = false;
        while (true) {
            authFailed |= root instanceof jakarta.mail.AuthenticationFailedException;
            if (root.getCause() == null || root.getCause() == root) {
                break;
            }
            root = root.getCause();
        }
        String message = root.getMessage() == null ? root.getClass().getSimpleName()
                : root.getMessage().replaceAll("\\s+", " ").trim();
        if (message.length() > 300) {
            message = message.substring(0, 300);
        }
        return authFailed
                ? "сервер не прийняв логін або пароль — перевірте MAIL_USERNAME і MAIL_PASSWORD "
                + "(для Gmail потрібен пароль застосунку, а не звичайний пароль). Відповідь сервера: " + message
                : message;
    }

    private void saveToOutbox(String to, String subject, String html) {
        try {
            Path dir = Path.of(properties.mail().outboxDir()).toAbsolutePath();
            Files.createDirectories(dir);
            String safeTo = to.replaceAll("[^A-Za-z0-9@._-]", "_");
            Path file = dir.resolve(FILE_TS.format(LocalDateTime.now()) + "_" + safeTo + ".html");
            String content = "<!-- To: " + escapeComment(to) + " | Subject: " + escapeComment(subject) + " -->\n" + html;
            Files.writeString(file, content, StandardCharsets.UTF_8);
            log.info("Лист «{}» для {} збережено у файл {}", subject, to, file);
        } catch (IOException e) {
            log.error("Не вдалося зберегти лист у outbox: {}", e.getMessage(), e);
        }
    }

    private static InternetAddress parseFrom(String from) throws MessagingException, UnsupportedEncodingException {
        String value = from.trim();
        int lt = value.indexOf('<');
        if (lt >= 0 && value.endsWith(">")) {
            String name = value.substring(0, lt).trim();
            return new InternetAddress(value.substring(lt + 1, value.length() - 1).trim(), name.isEmpty() ? null : name, "UTF-8");
        }
        return new InternetAddress(value);
    }

    private static String escapeComment(String value) {
        return value.replace("--", "—");
    }
}

package hotel.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;

/**
 * Автономний режим роботи: запускає вбудований сервер PostgreSQL усередині процесу застосунку.
 * <p>
 * Вмикається властивістю {@code app.embedded-db.enabled=true} (профіль {@code standalone}).
 * Дані зберігаються у теці {@code app.embedded-db.data-dir} і не втрачаються між перезапусками.
 * Для промислової експлуатації рекомендовано використовувати окремий сервер PostgreSQL.
 */
@Configuration
@ConditionalOnProperty(prefix = "app.embedded-db", name = "enabled", havingValue = "true")
public class EmbeddedPostgresConfig {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedPostgresConfig.class);

    @Bean(destroyMethod = "close")
    public EmbeddedPostgres embeddedPostgres(AppProperties properties) throws IOException {
        AppProperties.EmbeddedDb cfg = properties.embeddedDb();
        Path dataDir = Path.of(cfg.dataDir()).toAbsolutePath();
        Files.createDirectories(dataDir);
        log.info("Запуск вбудованого PostgreSQL на порту {} (дані: {})", cfg.port(), dataDir);
        EmbeddedPostgres.Builder builder = EmbeddedPostgres.builder();
        if (cfg.port() > 0) {
            builder.setPort(cfg.port()); // 0 — вільний порт обирається автоматично (тести)
        }
        return builder
                .setDataDirectory(dataDir)
                .setCleanDataDirectory(cfg.cleanDataDir())
                .setServerConfig("timezone", "UTC")
                .setLocaleConfig("encoding", "UTF8")
                .setLocaleConfig("locale", "C")
                // вбудований провайдер локалі PostgreSQL 17 коректно працює з кирилицею (lower/upper)
                .setLocaleConfig("locale-provider", "builtin")
                .setLocaleConfig("builtin-locale", "C.UTF-8")
                // стандартних 10 с замало на повільному диску або під час оновлень Windows
                .setPGStartupWait(Duration.ofSeconds(60))
                .start();
    }

    @Bean(destroyMethod = "close")
    public DataSource dataSource(EmbeddedPostgres postgres, AppProperties properties) throws SQLException {
        String database = properties.embeddedDb().database();
        createDatabaseIfMissing(postgres, database);
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:postgresql://localhost:" + postgres.getPort() + "/" + database);
        config.setUsername("postgres");
        config.setPassword("postgres");
        config.setMaximumPoolSize(10);
        config.setPoolName("embedded-pg");
        return new HikariDataSource(config);
    }

    private void createDatabaseIfMissing(EmbeddedPostgres postgres, String database) throws SQLException {
        if (!database.matches("[a-z_][a-z0-9_]*")) {
            throw new IllegalArgumentException("Некоректна назва бази даних: " + database);
        }
        try (Connection connection = postgres.getPostgresDatabase().getConnection();
             Statement statement = connection.createStatement()) {
            try (ResultSet rs = statement.executeQuery(
                    "SELECT 1 FROM pg_database WHERE datname = '" + database + "'")) {
                if (rs.next()) {
                    return;
                }
            }
            statement.execute("CREATE DATABASE " + database + " ENCODING 'UTF8'");
            log.info("Створено базу даних '{}'", database);
        }
    }
}

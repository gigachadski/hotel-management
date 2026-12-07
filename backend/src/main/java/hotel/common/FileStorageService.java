package hotel.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import hotel.config.AppProperties;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.UUID;

/**
 * Збереження завантажених файлів (фотографій номерів) у файловій системі.
 * Тип файлу визначається за «магічними байтами» вмісту, а не за розширенням чи заголовком Content-Type,
 * а ім'я файлу генерується випадково — це унеможливлює завантаження шкідливих файлів та path traversal.
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);
    private static final String SAFE_NAME = "[A-Za-z0-9-]+\\.(jpg|png|webp|svg)";

    private final Path root;

    public FileStorageService(AppProperties properties) {
        this.root = Path.of(properties.storage().uploadDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException("Не вдалося створити теку завантажень " + root, e);
        }
    }

    /** Зберігає зображення JPEG/PNG/WebP та повертає згенероване ім'я файлу. */
    public String storeImage(MultipartFile file, String subdir) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "Файл порожній");
        }
        try (InputStream in = file.getInputStream()) {
            byte[] header = in.readNBytes(12);
            String extension = detectImageExtension(header);
            if (extension == null) {
                throw ApiException.badRequest("UNSUPPORTED_FILE", "Дозволені лише зображення у форматах JPEG, PNG або WebP");
            }
            String name = UUID.randomUUID() + "." + extension;
            Path target = directory(subdir).resolve(name);
            try (InputStream full = file.getInputStream()) {
                Files.copy(full, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return name;
        } catch (IOException e) {
            throw new UncheckedIOException("Не вдалося зберегти файл", e);
        }
    }

    /** Записує файл із заданим вмістом (використовується для демонстраційних даних). */
    public String storeBytes(String subdir, String extension, byte[] content) {
        String name = UUID.randomUUID() + "." + extension;
        try {
            Files.write(directory(subdir).resolve(name), content);
            return name;
        } catch (IOException e) {
            throw new UncheckedIOException("Не вдалося зберегти файл", e);
        }
    }

    public void delete(String subdir, String fileName) {
        if (fileName == null || !fileName.matches(SAFE_NAME)) {
            return;
        }
        try {
            Files.deleteIfExists(directory(subdir).resolve(fileName));
        } catch (IOException e) {
            log.warn("Не вдалося видалити файл {}: {}", fileName, e.getMessage());
        }
    }

    private Path directory(String subdir) throws IOException {
        Path dir = root.resolve(subdir).normalize();
        if (!dir.startsWith(root)) {
            throw new IllegalArgumentException("Недопустимий шлях");
        }
        Files.createDirectories(dir);
        return dir;
    }

    static String detectImageExtension(byte[] h) {
        if (h.length >= 3 && (h[0] & 0xff) == 0xFF && (h[1] & 0xff) == 0xD8 && (h[2] & 0xff) == 0xFF) {
            return "jpg";
        }
        if (h.length >= 8 && Arrays.equals(Arrays.copyOf(h, 8),
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A})) {
            return "png";
        }
        if (h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') {
            return "webp";
        }
        return null;
    }
}

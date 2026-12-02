package com.realestate.storage;

import com.realestate.config.properties.ApplicationProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Stores property image binaries on local disk so Postgres/Supabase is not
 * used as a blob store (avoids free-tier egress burn).
 */
@Service
public class PropertyImageStorage {

    private static final Logger log = LoggerFactory.getLogger(PropertyImageStorage.class);

    private final Path root;

    public PropertyImageStorage(ApplicationProperties applicationProperties) {
        String configured = applicationProperties.getProperty().getImages().getUploadDir();
        this.root = Path.of(configured).toAbsolutePath().normalize();
    }

    @PostConstruct
    void ensureRoot() throws IOException {
        Files.createDirectories(root);
        log.info("Property image storage root: {}", root);
    }

    public boolean exists(Long imageId) {
        return resolveExisting(imageId).isPresent();
    }

    public Optional<byte[]> read(Long imageId) {
        return resolveExisting(imageId).flatMap(path -> {
            try {
                return Optional.of(Files.readAllBytes(path));
            } catch (IOException e) {
                log.warn("Failed to read image {} from disk: {}", imageId, e.getMessage());
                return Optional.empty();
            }
        });
    }

    public void write(Long imageId, byte[] data, String contentType) {
        if (imageId == null || data == null || data.length == 0) {
            return;
        }
        try {
            Files.createDirectories(root);
            delete(imageId);
            Path target = root.resolve(fileName(imageId, contentType));
            Files.write(target, data);
        } catch (IOException e) {
            throw new RuntimeException("Failed to store property image " + imageId + " on disk", e);
        }
    }

    public void delete(Long imageId) {
        if (imageId == null) {
            return;
        }
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(path -> matchesImageId(path, imageId))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException e) {
                            log.warn("Failed to delete {}: {}", path, e.getMessage());
                        }
                    });
        } catch (IOException e) {
            // Root may not exist yet during first boot.
        }
    }

    private Optional<Path> resolveExisting(Long imageId) {
        if (imageId == null || !Files.isDirectory(root)) {
            return Optional.empty();
        }
        try (Stream<Path> stream = Files.list(root)) {
            return stream
                    .filter(path -> matchesImageId(path, imageId))
                    .findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /**
     * Match {@code <id>.<ext>} exactly. A naive {@code startsWith(id + ".")} would
     * also match higher ids (e.g. id 4 matching {@code 40.jpg} / {@code 430.jpg}).
     */
    private static boolean matchesImageId(Path path, Long imageId) {
        String name = path.getFileName().toString();
        int dot = name.indexOf('.');
        if (dot <= 0) {
            return false;
        }
        try {
            return Long.parseLong(name.substring(0, dot)) == imageId;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static String fileName(Long imageId, String contentType) {
        String ext = extensionFor(contentType);
        return imageId + "." + ext;
    }

    private static String extensionFor(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "bin";
        }
        String normalized = contentType.toLowerCase(Locale.ROOT).trim();
        return switch (normalized) {
            case "image/jpeg", "image/jpg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            case "image/gif" -> "gif";
            default -> {
                int slash = normalized.lastIndexOf('/');
                yield slash >= 0 && slash < normalized.length() - 1
                        ? normalized.substring(slash + 1)
                        : "bin";
            }
        };
    }
}

package com.realestate.storage;

import com.realestate.entity.PropertyImage;
import com.realestate.repository.PropertyImageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One-shot: copy BYTEA images from DB onto local disk, then clear BYTEA so
 * future reads do not consume Supabase egress.
 *
 * Enable with EXPORT_IMAGES_TO_DISK=true (unset after success).
 * Processes one image per transaction to stay within Micro memory limits.
 */
@Component
@Order(100)
public class PropertyImageDiskExportRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PropertyImageDiskExportRunner.class);
    private static final int PAGE_SIZE = 20;

    private final PropertyImageRepository propertyImageRepository;
    private final PropertyImageStorage propertyImageStorage;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final boolean enabled;

    public PropertyImageDiskExportRunner(
            PropertyImageRepository propertyImageRepository,
            PropertyImageStorage propertyImageStorage,
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager) {
        this.propertyImageRepository = propertyImageRepository;
        this.propertyImageStorage = propertyImageStorage;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.enabled = Boolean.parseBoolean(System.getenv().getOrDefault("EXPORT_IMAGES_TO_DISK", "false"));
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }

        jdbcTemplate.execute("ALTER TABLE property_images ALTER COLUMN image_data DROP NOT NULL");
        log.info("Ensured property_images.image_data is nullable");

        long total = propertyImageRepository.count();
        int written = 0;
        int skipped = 0;
        int cleared = 0;
        int page = 0;

        log.info("Exporting {} property images from DB to disk (page size {})...", total, PAGE_SIZE);

        while (true) {
            var slice = propertyImageRepository.findAll(
                    PageRequest.of(page, PAGE_SIZE, Sort.by("id")));
            if (slice.isEmpty()) {
                break;
            }

            for (PropertyImage meta : slice.getContent()) {
                Long id = meta.getId();
                if (id == null) {
                    continue;
                }

                int[] result = transactionTemplate.execute(status -> exportOne(id));
                if (result == null) {
                    continue;
                }
                written += result[0];
                skipped += result[1];
                cleared += result[2];
            }

            if (!slice.hasNext()) {
                break;
            }
            page++;
        }

        log.info("Image export done: written={}, alreadyOnDiskOrEmpty={}, clearedBytea={}",
                written, skipped, cleared);
    }

    private int[] exportOne(Long id) {
        PropertyImage image = propertyImageRepository.findById(id).orElse(null);
        if (image == null) {
            return new int[] {0, 0, 0};
        }

        int written = 0;
        int skipped = 0;
        int cleared = 0;

        if (!propertyImageStorage.exists(id)) {
            byte[] data = image.getImageData();
            if (data != null && data.length > 0) {
                propertyImageStorage.write(id, data, image.getContentType());
                written = 1;
            } else {
                skipped = 1;
                return new int[] {written, skipped, cleared};
            }
        } else {
            skipped = 1;
        }

        if (image.getImageData() != null && image.getImageData().length > 0) {
            image.setImageData(null);
            propertyImageRepository.save(image);
            cleared = 1;
        }

        return new int[] {written, skipped, cleared};
    }
}

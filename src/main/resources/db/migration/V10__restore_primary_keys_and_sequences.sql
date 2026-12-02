-- Ensure primary keys, foreign keys, and identity sequences exist.
-- Safe to re-run against a database that already has these constraints.

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'properties_pkey'
    ) THEN
        ALTER TABLE properties ADD CONSTRAINT properties_pkey PRIMARY KEY (id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'property_images_pkey'
    ) THEN
        ALTER TABLE property_images ADD CONSTRAINT property_images_pkey PRIMARY KEY (id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'inquiries_pkey'
    ) THEN
        ALTER TABLE inquiries ADD CONSTRAINT inquiries_pkey PRIMARY KEY (id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'reviews_pkey'
    ) THEN
        ALTER TABLE reviews ADD CONSTRAINT reviews_pkey PRIMARY KEY (id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'users_pkey'
    ) THEN
        ALTER TABLE users ADD CONSTRAINT users_pkey PRIMARY KEY (id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_property_images_property'
    ) THEN
        ALTER TABLE property_images
            ADD CONSTRAINT fk_property_images_property
            FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_property_amenities_property'
    ) THEN
        ALTER TABLE property_amenities
            ADD CONSTRAINT fk_property_amenities_property
            FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_inquiry_property'
    ) THEN
        ALTER TABLE inquiries
            ADD CONSTRAINT fk_inquiry_property
            FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE SET NULL;
    END IF;
END $$;

-- Keep identity sequences ahead of existing rows so new inserts never collide.
SELECT setval(pg_get_serial_sequence('properties', 'id'), COALESCE((SELECT MAX(id) FROM properties), 1), true);
SELECT setval(pg_get_serial_sequence('property_images', 'id'), COALESCE((SELECT MAX(id) FROM property_images), 1), true);
SELECT setval(pg_get_serial_sequence('inquiries', 'id'), COALESCE((SELECT MAX(id) FROM inquiries), 1), true);
SELECT setval(pg_get_serial_sequence('reviews', 'id'), COALESCE((SELECT MAX(id) FROM reviews), 1), true);
SELECT setval(pg_get_serial_sequence('users', 'id'), COALESCE((SELECT MAX(id) FROM users), 1), true);

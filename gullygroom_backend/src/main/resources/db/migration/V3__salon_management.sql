-- ============================================================================
-- GullyGroom Module 03: Salon Management, Owner Onboarding & Admin Verification
-- ============================================================================

CREATE TABLE shops (
    id                      BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               UUID         NOT NULL,
    owner_user_id           BIGINT       NOT NULL,
    name                    VARCHAR(120) NOT NULL,
    slug                    VARCHAR(140) NOT NULL,
    description             VARCHAR(2000) NULL,
    shop_type               VARCHAR(20)  NOT NULL,
    contact_email           VARCHAR(255) NULL,
    contact_mobile          VARCHAR(20)  NULL,
    website_url             VARCHAR(255) NULL,
    business_reg_number     VARCHAR(100) NULL,
    status                  VARCHAR(20)  NOT NULL,
    latest_rejection_reason VARCHAR(500) NULL,
    verified_at             TIMESTAMPTZ  NULL,
    verified_by_user_id     BIGINT       NULL,
    version                 BIGINT       NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_shops_public_id UNIQUE (public_id),
    CONSTRAINT uq_shops_slug UNIQUE (slug),
    CONSTRAINT fk_shops_owner FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_shops_verified_by FOREIGN KEY (verified_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_shops_type CHECK (shop_type IN ('BARBER_SHOP', 'GENTS', 'LADIES', 'UNISEX')),
    CONSTRAINT chk_shops_status CHECK (status IN (
        'DRAFT', 'PENDING', 'ACTIVE', 'REJECTED', 'PAUSED', 'SUSPENDED', 'ARCHIVED'
    ))
);

CREATE INDEX idx_shops_owner_id ON shops (owner_user_id);
CREATE INDEX idx_shops_status ON shops (status);
CREATE INDEX idx_shops_type_status ON shops (shop_type, status);

CREATE TABLE shop_addresses (
    shop_id        BIGINT        PRIMARY KEY,
    address_line_1 VARCHAR(200)  NOT NULL,
    address_line_2 VARCHAR(200)  NULL,
    landmark       VARCHAR(150)  NULL,
    locality       VARCHAR(100)  NOT NULL,
    city           VARCHAR(100)  NOT NULL,
    district       VARCHAR(100)  NULL,
    state          VARCHAR(100)  NOT NULL,
    postal_code    VARCHAR(12)   NOT NULL,
    country_code   VARCHAR(2)    NOT NULL DEFAULT 'IN',
    latitude       NUMERIC(9, 6) NULL,
    longitude      NUMERIC(9, 6) NULL,
    timezone       VARCHAR(64)   NOT NULL DEFAULT 'Asia/Kolkata',
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_shop_addresses_shop FOREIGN KEY (shop_id) REFERENCES shops (id) ON DELETE RESTRICT,
    CONSTRAINT chk_shop_addresses_lat CHECK (latitude IS NULL OR (latitude >= -90 AND latitude <= 90)),
    CONSTRAINT chk_shop_addresses_lng CHECK (longitude IS NULL OR (longitude >= -180 AND longitude <= 180))
);

CREATE INDEX idx_shop_addresses_city_locality ON shop_addresses (city, locality);

CREATE TABLE shop_business_hours (
    id          BIGINT   GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shop_id     BIGINT   NOT NULL,
    day_of_week SMALLINT NOT NULL,
    closed      BOOLEAN  NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_sbh_shop FOREIGN KEY (shop_id) REFERENCES shops (id) ON DELETE RESTRICT,
    CONSTRAINT uq_sbh_shop_day UNIQUE (shop_id, day_of_week),
    CONSTRAINT chk_sbh_day CHECK (day_of_week BETWEEN 1 AND 7)
);

CREATE TABLE shop_business_intervals (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    business_hour_id BIGINT NOT NULL,
    start_time       TIME   NOT NULL,
    end_time         TIME   NOT NULL,
    CONSTRAINT fk_sbi_business_hour FOREIGN KEY (business_hour_id)
        REFERENCES shop_business_hours (id) ON DELETE CASCADE,
    CONSTRAINT chk_sbi_time_order CHECK (start_time < end_time)
);

CREATE TABLE shop_holidays (
    id                 UUID         PRIMARY KEY,
    shop_id            BIGINT       NOT NULL,
    start_date         DATE         NOT NULL,
    end_date           DATE         NOT NULL,
    closed             BOOLEAN      NOT NULL DEFAULT TRUE,
    special_open_time  TIME         NULL,
    special_close_time TIME         NULL,
    reason             VARCHAR(300) NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_sh_shop FOREIGN KEY (shop_id) REFERENCES shops (id) ON DELETE RESTRICT,
    CONSTRAINT chk_sh_dates CHECK (start_date <= end_date),
    CONSTRAINT chk_sh_special_hours CHECK (
        closed = TRUE
        OR (special_open_time IS NOT NULL AND special_close_time IS NOT NULL AND special_open_time < special_close_time)
    )
);

CREATE INDEX idx_shop_holidays_shop_dates ON shop_holidays (shop_id, start_date, end_date);

CREATE TABLE amenities (
    id         BIGINT      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code       VARCHAR(50) NOT NULL,
    name       VARCHAR(80) NOT NULL,
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_amenities_code UNIQUE (code)
);

INSERT INTO amenities (code, name) VALUES
    ('AC', 'Air Conditioning'),
    ('PARKING', 'Parking'),
    ('WIFI', 'Wi-Fi'),
    ('WAITING_AREA', 'Waiting Area'),
    ('WHEELCHAIR_ACCESS', 'Wheelchair Accessibility'),
    ('DIGITAL_PAYMENTS', 'Digital Payments'),
    ('WASHROOM', 'Washroom')
ON CONFLICT (code) DO NOTHING;

CREATE TABLE shop_amenities (
    shop_id    BIGINT NOT NULL,
    amenity_id BIGINT NOT NULL,
    PRIMARY KEY (shop_id, amenity_id),
    CONSTRAINT fk_sa_shop FOREIGN KEY (shop_id) REFERENCES shops (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sa_amenity FOREIGN KEY (amenity_id) REFERENCES amenities (id) ON DELETE RESTRICT
);

CREATE TABLE shop_policies (
    shop_id                 BIGINT      PRIMARY KEY,
    min_advance_minutes     INT         NOT NULL DEFAULT 30,
    max_advance_days        INT         NOT NULL DEFAULT 30,
    free_cancellation_hours INT         NOT NULL DEFAULT 24,
    cleanup_buffer_minutes  INT         NOT NULL DEFAULT 5,
    late_grace_minutes      INT         NOT NULL DEFAULT 10,
    walk_ins_accepted       BOOLEAN     NOT NULL DEFAULT TRUE,
    online_payment_accepted BOOLEAN     NOT NULL DEFAULT FALSE,
    pay_at_salon_accepted   BOOLEAN     NOT NULL DEFAULT TRUE,
    group_booking_accepted  BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_sp_shop FOREIGN KEY (shop_id) REFERENCES shops (id) ON DELETE RESTRICT,
    CONSTRAINT chk_sp_ranges CHECK (
        min_advance_minutes >= 0
        AND max_advance_days BETWEEN 1 AND 90
        AND free_cancellation_hours >= 0
        AND cleanup_buffer_minutes >= 0
        AND late_grace_minutes >= 0
    ),
    CONSTRAINT chk_sp_payment_method CHECK (
        online_payment_accepted = TRUE OR pay_at_salon_accepted = TRUE
    )
);

CREATE TABLE shop_documents (
    id                  UUID         PRIMARY KEY,
    shop_id             BIGINT       NOT NULL,
    category            VARCHAR(40)  NOT NULL,
    storage_key         VARCHAR(255) NOT NULL,
    verification_status VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_sd_shop FOREIGN KEY (shop_id) REFERENCES shops (id) ON DELETE RESTRICT,
    CONSTRAINT chk_sd_category CHECK (category IN (
        'BUSINESS_REGISTRATION', 'SHOP_LICENCE', 'OWNER_IDENTITY', 'ADDRESS_PROOF', 'OTHER'
    ))
);

CREATE TABLE shop_status_history (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shop_id         BIGINT       NOT NULL,
    actor_user_id   BIGINT       NOT NULL,
    previous_status VARCHAR(20)  NULL,
    new_status      VARCHAR(20)  NOT NULL,
    reason          VARCHAR(500) NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ssh_shop FOREIGN KEY (shop_id) REFERENCES shops (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ssh_actor FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX idx_ssh_shop_created ON shop_status_history (shop_id, created_at DESC);

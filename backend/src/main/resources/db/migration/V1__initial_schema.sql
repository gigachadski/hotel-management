-- =====================================================================
--  Початкова схема бази даних вебзастосунку підтримки діяльності готелю
-- =====================================================================

-- ---------- Користувачі та автентифікація ----------
CREATE TABLE users
(
    id                    BIGSERIAL PRIMARY KEY,
    email                 VARCHAR(255) NOT NULL,
    password_hash         VARCHAR(100) NOT NULL,
    first_name            VARCHAR(100) NOT NULL,
    last_name             VARCHAR(100) NOT NULL,
    phone                 VARCHAR(20),
    role                  VARCHAR(20)  NOT NULL,
    blocked               BOOLEAN      NOT NULL DEFAULT FALSE,
    blocked_reason        VARCHAR(500),
    failed_login_attempts INT          NOT NULL DEFAULT 0,
    locked_until          TIMESTAMPTZ,
    totp_secret           VARCHAR(64),
    totp_enabled          BOOLEAN      NOT NULL DEFAULT FALSE,
    totp_last_step        BIGINT,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_users_role CHECK (role IN ('GUEST', 'ADMIN', 'HOUSEKEEPER'))
);
-- Унікальність email без урахування регістру (B-Tree індекс)
CREATE UNIQUE INDEX ux_users_email ON users (lower(email));
CREATE INDEX ix_users_role ON users (role);

-- Сесії користувачів (refresh-токени зберігаються лише у вигляді SHA-256 хешу)
CREATE TABLE user_sessions
(
    id                 UUID PRIMARY KEY,
    user_id            BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    refresh_token_hash VARCHAR(64) NOT NULL UNIQUE,
    user_agent         VARCHAR(300),
    ip_address         VARCHAR(64),
    created_at         TIMESTAMPTZ NOT NULL,
    last_used_at       TIMESTAMPTZ NOT NULL,
    expires_at         TIMESTAMPTZ NOT NULL,
    revoked_at         TIMESTAMPTZ
);
CREATE INDEX ix_user_sessions_user ON user_sessions (user_id);

CREATE TABLE password_reset_tokens
(
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_password_reset_tokens_user ON password_reset_tokens (user_id);

-- ---------- Номерний фонд ----------
CREATE TABLE room_categories
(
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(1000),
    sort_order  INT          NOT NULL DEFAULT 0
);

CREATE TABLE rooms
(
    id                       BIGSERIAL PRIMARY KEY,
    number                   VARCHAR(10)    NOT NULL UNIQUE,
    name                     VARCHAR(150)   NOT NULL,
    category_id              BIGINT         NOT NULL REFERENCES room_categories (id),
    floor                    INT            NOT NULL DEFAULT 1,
    capacity                 INT            NOT NULL,
    beds                     INT            NOT NULL,
    area_sqm                 NUMERIC(6, 1),
    price_per_night          NUMERIC(10, 2) NOT NULL,
    description              VARCHAR(4000),
    amenities                VARCHAR(2000),
    housekeeping_status      VARCHAR(20)    NOT NULL DEFAULT 'CLEAN',
    cleaning_type            VARCHAR(20),
    housekeeping_assignee_id BIGINT REFERENCES users (id) ON DELETE SET NULL,
    housekeeping_updated_at  TIMESTAMPTZ,
    active                   BOOLEAN        NOT NULL DEFAULT TRUE,
    version                  BIGINT         NOT NULL DEFAULT 0,
    created_at               TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT ck_rooms_capacity CHECK (capacity BETWEEN 1 AND 20),
    CONSTRAINT ck_rooms_beds CHECK (beds BETWEEN 1 AND 20),
    CONSTRAINT ck_rooms_price CHECK (price_per_night > 0),
    CONSTRAINT ck_rooms_hk_status CHECK (housekeeping_status IN ('CLEAN', 'DIRTY', 'IN_PROGRESS', 'INSPECTION', 'OUT_OF_ORDER'))
);
CREATE INDEX ix_rooms_category ON rooms (category_id);

CREATE TABLE room_photos
(
    id         BIGSERIAL PRIMARY KEY,
    room_id    BIGINT       NOT NULL REFERENCES rooms (id) ON DELETE CASCADE,
    file_name  VARCHAR(200) NOT NULL,
    sort_order INT          NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_room_photos_room ON room_photos (room_id);

-- Журнал змін стану номерів (господарська служба)
CREATE TABLE housekeeping_log
(
    id            BIGSERIAL PRIMARY KEY,
    room_id       BIGINT      NOT NULL REFERENCES rooms (id) ON DELETE CASCADE,
    from_status   VARCHAR(20),
    to_status     VARCHAR(20) NOT NULL,
    cleaning_type VARCHAR(20),
    actor_id      BIGINT REFERENCES users (id) ON DELETE SET NULL,
    actor_name    VARCHAR(200),
    note          VARCHAR(500),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_housekeeping_log_room ON housekeeping_log (room_id, created_at DESC);

-- ---------- Бронювання ----------
CREATE TABLE bookings
(
    id                   BIGSERIAL PRIMARY KEY,
    code                 VARCHAR(12)    NOT NULL UNIQUE,
    room_id              BIGINT         NOT NULL REFERENCES rooms (id),
    guest_id             BIGINT REFERENCES users (id) ON DELETE SET NULL,
    guest_first_name     VARCHAR(100)   NOT NULL,
    guest_last_name      VARCHAR(100)   NOT NULL,
    guest_email          VARCHAR(255)   NOT NULL,
    guest_phone          VARCHAR(20),
    guests_count         INT            NOT NULL,
    check_in             DATE           NOT NULL,
    check_out            DATE           NOT NULL,
    nights               INT            NOT NULL,
    price_per_night      NUMERIC(10, 2) NOT NULL,
    accommodation_amount NUMERIC(12, 2) NOT NULL,
    tax_amount           NUMERIC(12, 2) NOT NULL,
    total_amount         NUMERIC(12, 2) NOT NULL,
    paid_amount          NUMERIC(12, 2) NOT NULL DEFAULT 0,
    refunded_amount      NUMERIC(12, 2) NOT NULL DEFAULT 0,
    status               VARCHAR(20)    NOT NULL,
    payment_status       VARCHAR(20)    NOT NULL,
    source               VARCHAR(20)    NOT NULL,
    refund_requested     BOOLEAN        NOT NULL DEFAULT FALSE,
    notes                VARCHAR(1000),
    cancellation_reason  VARCHAR(500),
    hold_expires_at      TIMESTAMPTZ,
    checked_in_at        TIMESTAMPTZ,
    checked_out_at       TIMESTAMPTZ,
    cancelled_at         TIMESTAMPTZ,
    created_by_id        BIGINT REFERENCES users (id) ON DELETE SET NULL,
    version              BIGINT         NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT ck_bookings_dates CHECK (check_out > check_in),
    CONSTRAINT ck_bookings_guests CHECK (guests_count > 0),
    CONSTRAINT ck_bookings_status CHECK (status IN ('PENDING', 'CONFIRMED', 'CHECKED_IN', 'CHECKED_OUT', 'CANCELLED')),
    CONSTRAINT ck_bookings_amounts CHECK (paid_amount >= 0 AND refunded_amount >= 0 AND refunded_amount <= paid_amount)
);
CREATE INDEX ix_bookings_room_dates ON bookings (room_id, check_in, check_out);
CREATE INDEX ix_bookings_guest ON bookings (guest_id);
CREATE INDEX ix_bookings_status ON bookings (status);
CREATE INDEX ix_bookings_last_name ON bookings (lower(guest_last_name));

-- Захист від овербукінгу на рівні СУБД: два активні бронювання одного номера
-- не можуть мати дати, що перетинаються. Потрібне розширення btree_gist.
DO
$$
    BEGIN
        BEGIN
            CREATE EXTENSION IF NOT EXISTS btree_gist;
        EXCEPTION
            WHEN OTHERS THEN
                RAISE WARNING 'Розширення btree_gist недоступне (%). Захист від перетину дат забезпечується лише на рівні застосунку.', SQLERRM;
        END;
        IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'btree_gist') THEN
            ALTER TABLE bookings
                ADD CONSTRAINT ex_bookings_no_overlap
                    EXCLUDE USING gist (room_id WITH =, daterange(check_in, check_out, '[)') WITH &&)
                    WHERE (status IN ('PENDING', 'CONFIRMED', 'CHECKED_IN'));
        END IF;
    END
$$;

-- Детальна історія подій бронювання
CREATE TABLE booking_events
(
    id         BIGSERIAL PRIMARY KEY,
    booking_id BIGINT      NOT NULL REFERENCES bookings (id) ON DELETE CASCADE,
    type       VARCHAR(30) NOT NULL,
    message    VARCHAR(500) NOT NULL,
    actor_id   BIGINT REFERENCES users (id) ON DELETE SET NULL,
    actor_name VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_booking_events_booking ON booking_events (booking_id, created_at);

-- ---------- Фінанси ----------
CREATE TABLE payments
(
    id                      BIGSERIAL PRIMARY KEY,
    public_id               UUID           NOT NULL UNIQUE,
    booking_id              BIGINT         NOT NULL REFERENCES bookings (id),
    type                    VARCHAR(10)    NOT NULL,
    method                  VARCHAR(20)    NOT NULL,
    status                  VARCHAR(20)    NOT NULL,
    amount                  NUMERIC(12, 2) NOT NULL,
    currency                VARCHAR(3)     NOT NULL,
    provider                VARCHAR(30),
    provider_session_id     VARCHAR(100),
    provider_transaction_id VARCHAR(100),
    card_last4              VARCHAR(4),
    description             VARCHAR(500),
    failure_reason          VARCHAR(500),
    parent_payment_id       BIGINT REFERENCES payments (id),
    created_by_id           BIGINT REFERENCES users (id) ON DELETE SET NULL,
    created_at              TIMESTAMPTZ    NOT NULL DEFAULT now(),
    completed_at            TIMESTAMPTZ,
    CONSTRAINT ck_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_payments_type CHECK (type IN ('PAYMENT', 'REFUND')),
    CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'CANCELLED'))
);
CREATE INDEX ix_payments_booking ON payments (booking_id);
CREATE INDEX ix_payments_created ON payments (created_at DESC);
CREATE INDEX ix_payments_session ON payments (provider_session_id);

-- Таблиця тестового (sandbox) платіжного шлюзу. Емулює стан зовнішньої платіжної системи.
CREATE TABLE gateway_sandbox_sessions
(
    id                 VARCHAR(40) PRIMARY KEY,
    merchant_reference VARCHAR(100)   NOT NULL,
    amount             NUMERIC(12, 2) NOT NULL,
    currency           VARCHAR(3)     NOT NULL,
    description        VARCHAR(300),
    merchant_name      VARCHAR(200),
    return_url         VARCHAR(500)   NOT NULL,
    callback_url       VARCHAR(500)   NOT NULL,
    status             VARCHAR(20)    NOT NULL,
    transaction_id     VARCHAR(40) UNIQUE,
    card_last4         VARCHAR(4),
    failure_reason     VARCHAR(300),
    refunded_amount    NUMERIC(12, 2) NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ    NOT NULL,
    expires_at         TIMESTAMPTZ    NOT NULL,
    completed_at       TIMESTAMPTZ
);

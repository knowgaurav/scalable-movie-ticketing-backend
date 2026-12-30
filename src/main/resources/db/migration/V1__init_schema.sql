-- Pooled sequences (allocationSize = 50) for Hibernate JDBC batching
CREATE SEQUENCE movies_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE theaters_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE screens_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE seats_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE movie_shows_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE app_users_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE bookings_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE booking_seats_seq START WITH 1 INCREMENT BY 50;

-- Movies catalog
CREATE TABLE movies (
    id               BIGINT PRIMARY KEY,
    title            VARCHAR(255)   NOT NULL,
    description      VARCHAR(2000),
    genre            VARCHAR(100)   NOT NULL,
    language         VARCHAR(50)    NOT NULL,
    duration_minutes INTEGER        NOT NULL CHECK (duration_minutes > 0),
    price            NUMERIC(10, 2) NOT NULL CHECK (price > 0),
    release_date     DATE,
    version          BIGINT         NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_movies_title ON movies (LOWER(title));
CREATE INDEX idx_movies_price ON movies (price);

-- Theaters
CREATE TABLE theaters (
    id         BIGINT PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    city       VARCHAR(100) NOT NULL,
    address    VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_theaters_city ON theaters (city);

-- Screens inside theaters
CREATE TABLE screens (
    id          BIGINT PRIMARY KEY,
    theater_id  BIGINT       NOT NULL,
    name        VARCHAR(100) NOT NULL,
    total_seats INTEGER      NOT NULL CHECK (total_seats > 0),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_screens_theater FOREIGN KEY (theater_id) REFERENCES theaters (id) ON DELETE CASCADE,
    CONSTRAINT uk_screens_theater_name UNIQUE (theater_id, name)
);

CREATE INDEX idx_screens_theater_id ON screens (theater_id);

-- Seats inside screens
CREATE TABLE seats (
    id          BIGINT PRIMARY KEY,
    screen_id   BIGINT      NOT NULL,
    row_label   VARCHAR(10) NOT NULL,
    seat_number VARCHAR(20) NOT NULL,
    seat_type   VARCHAR(32) NOT NULL DEFAULT 'REGULAR',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_seats_screen FOREIGN KEY (screen_id) REFERENCES screens (id) ON DELETE CASCADE,
    CONSTRAINT uk_seats_screen_number UNIQUE (screen_id, seat_number)
);

CREATE INDEX idx_seats_screen_id ON seats (screen_id);

-- Movie shows scheduled on a screen
CREATE TABLE movie_shows (
    id         BIGINT PRIMARY KEY,
    movie_id   BIGINT         NOT NULL,
    screen_id  BIGINT         NOT NULL,
    show_time  TIMESTAMPTZ    NOT NULL,
    price      NUMERIC(10, 2) NOT NULL CHECK (price > 0),
    version    BIGINT         NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_movie_shows_movie FOREIGN KEY (movie_id) REFERENCES movies (id),
    CONSTRAINT fk_movie_shows_screen FOREIGN KEY (screen_id) REFERENCES screens (id),
    CONSTRAINT uk_movie_shows_screen_time UNIQUE (screen_id, show_time)
);

CREATE INDEX idx_movie_shows_movie_id ON movie_shows (movie_id);
CREATE INDEX idx_movie_shows_screen_id ON movie_shows (screen_id);
CREATE INDEX idx_movie_shows_show_time ON movie_shows (show_time);

-- Registered users
CREATE TABLE app_users (
    id            BIGINT PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(32)  NOT NULL DEFAULT 'USER',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_app_users_email UNIQUE (email)
);

-- Bookings
CREATE TABLE bookings (
    id           BIGINT PRIMARY KEY,
    user_id      BIGINT         NOT NULL,
    show_id      BIGINT         NOT NULL,
    total_amount NUMERIC(12, 2) NOT NULL CHECK (total_amount >= 0),
    status       VARCHAR(32)    NOT NULL DEFAULT 'CONFIRMED',
    version      BIGINT         NOT NULL DEFAULT 0,
    booked_at    TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_bookings_user FOREIGN KEY (user_id) REFERENCES app_users (id),
    CONSTRAINT fk_bookings_show FOREIGN KEY (show_id) REFERENCES movie_shows (id)
);

CREATE INDEX idx_bookings_user_id ON bookings (user_id);
CREATE INDEX idx_bookings_show_id ON bookings (show_id);
CREATE INDEX idx_bookings_user_booked_at ON bookings (user_id, booked_at DESC);

-- Booking seats (database-level safeguard against double booking)
CREATE TABLE booking_seats (
    id         BIGINT PRIMARY KEY,
    booking_id BIGINT      NOT NULL,
    show_id    BIGINT      NOT NULL,
    seat_id    BIGINT      NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_booking_seats_booking FOREIGN KEY (booking_id) REFERENCES bookings (id) ON DELETE CASCADE,
    CONSTRAINT fk_booking_seats_show FOREIGN KEY (show_id) REFERENCES movie_shows (id),
    CONSTRAINT fk_booking_seats_seat FOREIGN KEY (seat_id) REFERENCES seats (id),
    CONSTRAINT uk_booking_seats_show_seat UNIQUE (show_id, seat_id)
);

CREATE INDEX idx_booking_seats_booking_id ON booking_seats (booking_id);
CREATE INDEX idx_booking_seats_show_id ON booking_seats (show_id);
CREATE INDEX idx_booking_seats_seat_id ON booking_seats (seat_id);

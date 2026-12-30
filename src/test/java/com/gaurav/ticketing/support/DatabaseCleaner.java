package com.gaurav.ticketing.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseCleaner {

    private final JdbcTemplate jdbcTemplate;

    public DatabaseCleaner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void clean() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE
                    booking_seats,
                    bookings,
                    movie_shows,
                    seats,
                    screens,
                    theaters,
                    movies,
                    app_users
                RESTART IDENTITY CASCADE
                """);
    }
}

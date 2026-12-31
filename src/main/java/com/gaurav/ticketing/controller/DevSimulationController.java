package com.gaurav.ticketing.controller;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("dev")
@RequestMapping("/api/dev")
public class DevSimulationController {

    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;

    public DevSimulationController(JdbcTemplate jdbcTemplate, StringRedisTemplate stringRedisTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @PostMapping("/shows/{showId}/reset")
    @Transactional
    public ResponseEntity<Map<String, Object>> resetShow(@PathVariable Long showId) {
        int removedSeats = jdbcTemplate.update("DELETE FROM booking_seats WHERE show_id = ?", showId);
        int removedBookings = jdbcTemplate.update("DELETE FROM bookings WHERE show_id = ?", showId);

        List<Long> seatIds = jdbcTemplate.queryForList(
                """
                SELECT s.id
                FROM seats s
                JOIN movie_shows ms ON ms.screen_id = s.screen_id
                WHERE ms.id = ?
                """,
                Long.class,
                showId
        );
        Set<String> holdKeys = seatIds.stream()
                .map(seatId -> "ticketing:seat-hold:" + showId + ":" + seatId)
                .collect(java.util.stream.Collectors.toSet());
        Long clearedHolds = holdKeys.isEmpty() ? 0L : stringRedisTemplate.delete(holdKeys);

        return ResponseEntity.ok(Map.of(
                "showId", showId,
                "removedBookings", removedBookings,
                "removedBookingSeats", removedSeats,
                "clearedRedisHolds", clearedHolds != null ? clearedHolds : 0L
        ));
    }
}

package com.gaurav.ticketing.dto.show;

import java.time.Instant;
import java.util.List;

public record SeatHoldResponse(
        Long showId,
        List<Long> seatIds,
        Instant expiresAt
) {
}

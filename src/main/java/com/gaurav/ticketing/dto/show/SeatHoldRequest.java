package com.gaurav.ticketing.dto.show;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SeatHoldRequest(
        @NotEmpty(message = "At least one seat ID is required")
        @Size(max = 20, message = "Cannot hold more than 20 seats in a single request")
        List<
                @NotNull(message = "Seat ID must not be null")
                @Positive(message = "Seat ID must be positive")
                Long> seatIds
) {
}

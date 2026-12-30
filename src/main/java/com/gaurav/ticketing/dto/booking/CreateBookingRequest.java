package com.gaurav.ticketing.dto.booking;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateBookingRequest(
        @NotNull(message = "Show ID is required")
        @Positive(message = "Show ID must be positive")
        Long showId,

        @NotEmpty(message = "At least one seat ID is required")
        @Size(max = 20, message = "Cannot book more than 20 seats in a single booking")
        List<
                @NotNull(message = "Seat ID must not be null")
                @Positive(message = "Seat ID must be positive")
                Long> seatIds
) {
}

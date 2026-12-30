package com.gaurav.ticketing.event;

import com.gaurav.ticketing.entity.Booking;
import com.gaurav.ticketing.entity.BookingSeat;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BookingConfirmedEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        Long bookingId,
        Long userId,
        String userEmail,
        Long showId,
        List<Long> seatIds,
        BigDecimal totalAmount
) {
    public static final String EVENT_TYPE = "booking.confirmed";
    public static final int CURRENT_SCHEMA_VERSION = 1;

    public static BookingConfirmedEvent from(Booking booking, String userEmail) {
        List<Long> seatIds = booking.getBookingSeats().stream()
                .map(BookingSeat::getSeat)
                .map(seat -> seat.getId())
                .sorted()
                .toList();

        return new BookingConfirmedEvent(
                UUID.randomUUID(),
                EVENT_TYPE,
                CURRENT_SCHEMA_VERSION,
                Instant.now(),
                booking.getId(),
                booking.getUser().getId(),
                userEmail,
                booking.getShow().getId(),
                seatIds,
                booking.getTotalAmount()
        );
    }
}

package com.gaurav.ticketing.dto.booking;

import com.gaurav.ticketing.entity.Booking;
import com.gaurav.ticketing.entity.BookingSeat;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

public record BookingResponse(
        Long bookingId,
        Long showId,
        List<Long> seatIds,
        List<BookedSeatResponse> seats,
        BigDecimal totalAmount,
        String status,
        Instant bookedAt
) {
    public static BookingResponse from(Booking booking) {
        return from(booking, booking.getBookingSeats());
    }

    public static BookingResponse from(Booking booking, List<BookingSeat> bookingSeats) {
        List<BookedSeatResponse> seatResponses = bookingSeats.stream()
                .map(BookingSeat::getSeat)
                .sorted(Comparator.comparing(seat -> seat.getId() != null ? seat.getId() : Long.MAX_VALUE))
                .map(BookedSeatResponse::from)
                .toList();

        List<Long> seatIds = seatResponses.stream()
                .map(BookedSeatResponse::seatId)
                .toList();

        return new BookingResponse(
                booking.getId(),
                booking.getShow().getId(),
                seatIds,
                seatResponses,
                booking.getTotalAmount(),
                booking.getStatus().name(),
                booking.getBookedAt()
        );
    }
}

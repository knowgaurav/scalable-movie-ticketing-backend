package com.gaurav.ticketing.dto.booking;

import com.gaurav.ticketing.entity.Seat;

public record BookedSeatResponse(
        Long seatId,
        String rowLabel,
        String seatNumber,
        String seatType
) {
    public static BookedSeatResponse from(Seat seat) {
        return new BookedSeatResponse(
                seat.getId(),
                seat.getRowLabel(),
                seat.getSeatNumber(),
                seat.getSeatType().name()
        );
    }
}

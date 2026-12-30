package com.gaurav.ticketing.dto.show;

import com.gaurav.ticketing.entity.Seat;

public record ShowSeatResponse(
        Long seatId,
        String rowLabel,
        String seatNumber,
        String seatType,
        SeatAvailabilityStatus status
) {
    public static ShowSeatResponse from(Seat seat, SeatAvailabilityStatus status) {
        return new ShowSeatResponse(
                seat.getId(),
                seat.getRowLabel(),
                seat.getSeatNumber(),
                seat.getSeatType().name(),
                status
        );
    }
}

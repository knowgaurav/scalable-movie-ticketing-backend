package com.gaurav.ticketing.service;

import com.gaurav.ticketing.event.BookingConfirmedEvent;
import com.gaurav.ticketing.observability.BookingMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class BookingNotificationService {

    private static final Logger log = LoggerFactory.getLogger(BookingNotificationService.class);

    private final BookingMetrics bookingMetrics;

    public BookingNotificationService(BookingMetrics bookingMetrics) {
        this.bookingMetrics = bookingMetrics;
    }

    public void sendBookingConfirmation(BookingConfirmedEvent event) {
        // In production this dispatches to an email/SMS provider (SES, SendGrid, etc.)
        log.info(
                "Dispatched booking confirmation notification eventId={} bookingId={} showId={} seats={} totalAmount={}",
                event.eventId(),
                event.bookingId(),
                event.showId(),
                event.seatIds(),
                event.totalAmount()
        );
        bookingMetrics.incrementNotificationsSent();
    }
}

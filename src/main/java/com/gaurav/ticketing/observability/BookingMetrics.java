package com.gaurav.ticketing.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
public class BookingMetrics {

    private final Counter bookingsCreated;
    private final Counter seatAlreadyBookedConflicts;
    private final Counter seatTemporarilyHeldConflicts;
    private final Counter seatHoldsAcquired;
    private final Counter seatHoldsRejected;
    private final Counter notificationsSent;
    private final Counter notificationsDuplicate;
    private final Counter notificationsDeadLettered;
    private final Timer bookingDuration;
    private final MeterRegistry meterRegistry;

    public BookingMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.bookingsCreated = Counter.builder("ticketing.bookings.confirmed")
                .description("Total number of confirmed seat bookings")
                .register(meterRegistry);
        this.seatAlreadyBookedConflicts = Counter.builder("ticketing.bookings.conflicts")
                .description("Total number of booking conflicts")
                .tag("reason", "already_booked")
                .register(meterRegistry);
        this.seatTemporarilyHeldConflicts = Counter.builder("ticketing.bookings.conflicts")
                .description("Total number of booking conflicts")
                .tag("reason", "temporarily_held")
                .register(meterRegistry);
        this.seatHoldsAcquired = Counter.builder("ticketing.seat.holds.acquired")
                .description("Total number of Redis seat holds acquired")
                .register(meterRegistry);
        this.seatHoldsRejected = Counter.builder("ticketing.seat.holds.rejected")
                .description("Total number of Redis seat hold requests rejected due to contention")
                .register(meterRegistry);
        this.notificationsSent = Counter.builder("ticketing.notifications.sent")
                .description("Total number of booking confirmation notifications dispatched")
                .register(meterRegistry);
        this.notificationsDuplicate = Counter.builder("ticketing.notifications.duplicate")
                .description("Total number of duplicate booking events skipped by idempotent consumer")
                .register(meterRegistry);
        this.notificationsDeadLettered = Counter.builder("ticketing.notifications.dlt")
                .description("Total number of booking events routed to the dead-letter topic")
                .register(meterRegistry);
        this.bookingDuration = Timer.builder("ticketing.bookings.duration")
                .description("Duration of transactional seat booking operations")
                .register(meterRegistry);
    }

    public <T> T recordBookingDuration(Supplier<T> operation) {
        return bookingDuration.record(operation);
    }

    public void incrementBookingsCreated() {
        bookingsCreated.increment();
    }

    public void incrementAlreadyBookedConflict() {
        seatAlreadyBookedConflicts.increment();
    }

    public void incrementTemporarilyHeldConflict() {
        seatTemporarilyHeldConflicts.increment();
    }

    public void incrementSeatHoldsAcquired() {
        seatHoldsAcquired.increment();
    }

    public void incrementSeatHoldsRejected() {
        seatHoldsRejected.increment();
    }

    public void incrementNotificationsSent() {
        notificationsSent.increment();
    }

    public void incrementNotificationsDuplicate() {
        notificationsDuplicate.increment();
    }

    public void incrementNotificationsDeadLettered() {
        notificationsDeadLettered.increment();
    }

    public void incrementRateLimitRejected(String scope) {
        Counter.builder("ticketing.ratelimit.rejected")
                .description("Total number of requests rejected by rate limiting")
                .tag("scope", scope)
                .register(meterRegistry)
                .increment();
    }
}

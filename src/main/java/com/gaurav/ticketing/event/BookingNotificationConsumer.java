package com.gaurav.ticketing.event;

import com.gaurav.ticketing.observability.BookingMetrics;
import com.gaurav.ticketing.service.BookingNotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class BookingNotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(BookingNotificationConsumer.class);

    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;
    private final ProcessedEventService processedEventService;
    private final BookingNotificationService notificationService;
    private final BookingMetrics bookingMetrics;

    public BookingNotificationConsumer(
            JsonMapper jsonMapper,
            TransactionTemplate transactionTemplate,
            ProcessedEventService processedEventService,
            BookingNotificationService notificationService,
            BookingMetrics bookingMetrics
    ) {
        this.jsonMapper = jsonMapper;
        this.transactionTemplate = transactionTemplate;
        this.processedEventService = processedEventService;
        this.notificationService = notificationService;
        this.bookingMetrics = bookingMetrics;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.booking-confirmed:booking.confirmed}",
            groupId = "${spring.kafka.consumer.group-id:ticketing-notifications}"
    )
    public void onMessage(String payload) {
        BookingConfirmedEvent event = deserializeAndValidate(payload);

        transactionTemplate.executeWithoutResult(status -> {
            if (!processedEventService.markIfNew(event.eventId(), event.eventType())) {
                log.info("Skipping duplicate BookingConfirmedEvent eventId={} bookingId={}",
                        event.eventId(), event.bookingId());
                bookingMetrics.incrementNotificationsDuplicate();
                return;
            }
            notificationService.sendBookingConfirmation(event);
        });
    }

    @KafkaListener(
            topics = "${app.kafka.topics.booking-confirmed:booking.confirmed}.dlt",
            groupId = "${spring.kafka.consumer.group-id:ticketing-notifications}-dlt"
    )
    public void onDeadLetter(String payload) {
        log.error("Received dead-letter event on booking.confirmed.dlt (payload length={})",
                payload != null ? payload.length() : 0);
        bookingMetrics.incrementNotificationsDeadLettered();
    }

    private BookingConfirmedEvent deserializeAndValidate(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("Event payload must not be blank");
        }
        final BookingConfirmedEvent event;
        try {
            event = jsonMapper.readValue(payload, BookingConfirmedEvent.class);
        } catch (JacksonException ex) {
            throw new IllegalArgumentException("Malformed BookingConfirmedEvent JSON", ex);
        }
        if (event.eventId() == null || event.bookingId() == null || event.eventType() == null) {
            throw new IllegalArgumentException("Missing required fields in BookingConfirmedEvent");
        }
        return event;
    }
}

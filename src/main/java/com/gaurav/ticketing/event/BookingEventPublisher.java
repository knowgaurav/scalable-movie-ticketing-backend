package com.gaurav.ticketing.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.json.JsonMapper;

@Component
public class BookingEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(BookingEventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;
    private final String bookingConfirmedTopic;

    public BookingEventPublisher(
            KafkaTemplate<String, String> kafkaTemplate,
            JsonMapper jsonMapper,
            @Value("${app.kafka.topics.booking-confirmed:booking.confirmed}") String bookingConfirmedTopic
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
        this.bookingConfirmedTopic = bookingConfirmedTopic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingConfirmed(BookingConfirmedEvent event) {
        String key = String.valueOf(event.bookingId());
        String payload = jsonMapper.writeValueAsString(event);

        kafkaTemplate.send(bookingConfirmedTopic, key, payload)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error(
                                "Failed to publish BookingConfirmedEvent eventId={} bookingId={} to topic={}",
                                event.eventId(), event.bookingId(), bookingConfirmedTopic, ex
                        );
                    } else {
                        log.info(
                                "Published BookingConfirmedEvent eventId={} bookingId={} topic={} partition={} offset={}",
                                event.eventId(),
                                event.bookingId(),
                                bookingConfirmedTopic,
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset()
                        );
                    }
                });
    }
}

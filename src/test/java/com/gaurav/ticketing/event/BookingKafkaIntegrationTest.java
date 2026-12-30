package com.gaurav.ticketing.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.ticketing.TestcontainersConfig;
import com.gaurav.ticketing.dto.auth.AuthResponse;
import com.gaurav.ticketing.dto.auth.LoginRequest;
import com.gaurav.ticketing.dto.auth.RegisterRequest;
import com.gaurav.ticketing.dto.booking.BookingResponse;
import com.gaurav.ticketing.dto.booking.CreateBookingRequest;
import com.gaurav.ticketing.entity.Movie;
import com.gaurav.ticketing.entity.MovieShow;
import com.gaurav.ticketing.entity.Screen;
import com.gaurav.ticketing.entity.Seat;
import com.gaurav.ticketing.entity.SeatType;
import com.gaurav.ticketing.entity.Theater;
import com.gaurav.ticketing.repository.MovieRepository;
import com.gaurav.ticketing.repository.MovieShowRepository;
import com.gaurav.ticketing.repository.ScreenRepository;
import com.gaurav.ticketing.repository.SeatRepository;
import com.gaurav.ticketing.repository.TheaterRepository;
import com.gaurav.ticketing.support.DatabaseCleaner;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class BookingKafkaIntegrationTest {

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private TheaterRepository theaterRepository;

    @Autowired
    private ScreenRepository screenRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private MovieShowRepository movieShowRepository;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Value("${app.kafka.topics.booking-confirmed:booking.confirmed}")
    private String bookingConfirmedTopic;

    private MovieShow show;
    private Seat seatA1;
    private String userToken;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();

        Movie movie = movieRepository.saveAndFlush(Movie.create(
                "Blade Runner 2049", "Neo-noir sci-fi", "Sci-Fi", "English",
                164, new BigDecimal("320.00"), LocalDate.of(2017, 10, 6)
        ));
        Theater theater = theaterRepository.saveAndFlush(Theater.create("PVR IMAX", "Bengaluru", "Forum Mall"));
        Screen screen = screenRepository.saveAndFlush(Screen.create(theater, "IMAX 1", 100));
        seatA1 = seatRepository.saveAndFlush(Seat.create(screen, "A", "A1", SeatType.VIP));
        show = movieShowRepository.saveAndFlush(MovieShow.create(
                movie, screen, Instant.now().plus(6, ChronoUnit.HOURS), new BigDecimal("320.00")
        ));

        userToken = registerAndLogin("kafka-buyer@example.com", "password123");
    }

    @Test
    void bookingConfirmation_whenCommitted_shouldPublishToKafkaAndProcessIdempotently() throws Exception {
        double sentBefore = counterValue("ticketing.notifications.sent");
        double duplicatesBefore = counterValue("ticketing.notifications.duplicate");

        BookingResponse booking = restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(userToken))
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(BookingResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(booking).isNotNull();

        awaitCondition(Duration.ofSeconds(15), () -> counterValue("ticketing.notifications.sent") >= sentBefore + 1.0);

        List<UUID> processedIds = jdbcTemplate.queryForList("SELECT event_id FROM processed_events", UUID.class);
        assertThat(processedIds).hasSize(1);
        UUID processedEventId = processedIds.getFirst();

        // Re-deliver duplicate event with the same eventId directly to Kafka
        var duplicateEvent = new BookingConfirmedEvent(
                processedEventId,
                BookingConfirmedEvent.EVENT_TYPE,
                BookingConfirmedEvent.CURRENT_SCHEMA_VERSION,
                Instant.now(),
                booking.bookingId(),
                1L,
                "kafka-buyer@example.com",
                show.getId(),
                List.of(seatA1.getId()),
                new BigDecimal("320.00")
        );
        kafkaTemplate.send(
                bookingConfirmedTopic,
                String.valueOf(booking.bookingId()),
                jsonMapper.writeValueAsString(duplicateEvent)
        ).get();

        awaitCondition(Duration.ofSeconds(15), () -> counterValue("ticketing.notifications.duplicate") >= duplicatesBefore + 1.0);

        // Notification was NOT sent twice and processed_events still has 1 row
        assertThat(counterValue("ticketing.notifications.sent")).isEqualTo(sentBefore + 1.0);
        Integer totalRows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM processed_events", Integer.class);
        assertThat(totalRows).isEqualTo(1);
    }

    @Test
    void poisonEvent_whenMalformedJsonSent_shouldRouteToDeadLetterTopic() throws Exception {
        double dltBefore = counterValue("ticketing.notifications.dlt");

        kafkaTemplate.send(bookingConfirmedTopic, "poison-key", "{malformed-json").get();

        awaitCondition(Duration.ofSeconds(15), () -> counterValue("ticketing.notifications.dlt") >= dltBefore + 1.0);
        assertThat(counterValue("ticketing.notifications.dlt")).isGreaterThanOrEqualTo(dltBefore + 1.0);
    }

    private double counterValue(String name) {
        var counter = meterRegistry.find(name).counter();
        return counter != null ? counter.count() : 0.0;
    }

    private void awaitCondition(Duration timeout, BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(100);
        }
        assertThat(condition.getAsBoolean()).as("Condition was not met within %s", timeout).isTrue();
    }

    private String registerAndLogin(String email, String password) {
        restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest(email, password))
                .exchange()
                .expectStatus().isCreated();

        AuthResponse auth = restTestClient.post()
                .uri("/api/auth/login")
                .body(new LoginRequest(email, password))
                .exchange()
                .expectStatus().isOk()
                .expectBody(AuthResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(auth).isNotNull();
        return auth.accessToken();
    }
}

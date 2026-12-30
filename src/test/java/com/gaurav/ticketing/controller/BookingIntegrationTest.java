package com.gaurav.ticketing.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.ticketing.TestcontainersConfig;
import com.gaurav.ticketing.dto.auth.AuthResponse;
import com.gaurav.ticketing.dto.auth.LoginRequest;
import com.gaurav.ticketing.dto.auth.RegisterRequest;
import com.gaurav.ticketing.dto.booking.BookingResponse;
import com.gaurav.ticketing.dto.booking.CreateBookingRequest;
import com.gaurav.ticketing.dto.common.PageResponse;
import com.gaurav.ticketing.entity.Movie;
import com.gaurav.ticketing.entity.MovieShow;
import com.gaurav.ticketing.entity.Screen;
import com.gaurav.ticketing.entity.Seat;
import com.gaurav.ticketing.entity.SeatType;
import com.gaurav.ticketing.entity.Theater;
import com.gaurav.ticketing.repository.BookingRepository;
import com.gaurav.ticketing.repository.BookingSeatRepository;
import com.gaurav.ticketing.repository.MovieRepository;
import com.gaurav.ticketing.repository.MovieShowRepository;
import com.gaurav.ticketing.repository.ScreenRepository;
import com.gaurav.ticketing.repository.SeatRepository;
import com.gaurav.ticketing.repository.TheaterRepository;
import com.gaurav.ticketing.support.DatabaseCleaner;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class BookingIntegrationTest {

    private static final ParameterizedTypeReference<PageResponse<BookingResponse>> BOOKING_PAGE_TYPE =
            new ParameterizedTypeReference<>() {};

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private MovieShowRepository movieShowRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private ScreenRepository screenRepository;

    @Autowired
    private TheaterRepository theaterRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private MovieShow show;
    private Seat seatA1;
    private Seat seatA2;
    private Seat otherScreenSeat;
    private String user1Token;
    private String user2Token;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();

        Movie movie = movieRepository.saveAndFlush(Movie.create(
                "Interstellar", "Space epic", "Sci-Fi", "English",
                169, new BigDecimal("300.00"), LocalDate.of(2014, 11, 7)
        ));
        Theater theater = theaterRepository.saveAndFlush(Theater.create("PVR IMAX", "Bengaluru", "MG Road"));
        Screen screen1 = screenRepository.saveAndFlush(Screen.create(theater, "Screen 1", 100));
        Screen screen2 = screenRepository.saveAndFlush(Screen.create(theater, "Screen 2", 80));

        seatA1 = seatRepository.saveAndFlush(Seat.create(screen1, "A", "A1", SeatType.PREMIUM));
        seatA2 = seatRepository.saveAndFlush(Seat.create(screen1, "A", "A2", SeatType.PREMIUM));
        otherScreenSeat = seatRepository.saveAndFlush(Seat.create(screen2, "B", "B1", SeatType.REGULAR));

        show = movieShowRepository.saveAndFlush(MovieShow.create(
                movie, screen1, Instant.now().plus(4, ChronoUnit.HOURS), new BigDecimal("300.00")
        ));

        user1Token = registerAndLogin("alice@example.com", "password123");
        user2Token = registerAndLogin("bob@example.com", "password123");
    }

    @Test
    void createBooking_whenValidRequest_shouldReturn201AndPersistSeats() {
        BookingResponse created = restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId(), seatA2.getId())))
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().exists("Location")
                .expectBody(BookingResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(created).isNotNull();
        assertThat(created.bookingId()).isNotNull();
        assertThat(created.showId()).isEqualTo(show.getId());
        assertThat(created.seatIds()).containsExactlyInAnyOrder(seatA1.getId(), seatA2.getId());
        assertThat(created.totalAmount()).isEqualByComparingTo("600.00");
        assertThat(created.status()).isEqualTo("CONFIRMED");

        assertThat(bookingRepository.count()).isEqualTo(1);
        assertThat(bookingSeatRepository.count()).isEqualTo(2);
    }

    @Test
    void createBooking_whenUnauthenticated_shouldReturn401AndNotPersist() {
        restTestClient.post()
                .uri("/api/bookings")
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(bookingRepository.count()).isZero();
    }

    @Test
    void createBooking_whenDuplicateSeatIds_shouldReturn400() {
        restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId(), seatA1.getId())))
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("DUPLICATE_SEAT_IDS");
    }

    @Test
    void createBooking_whenSeatFromAnotherScreen_shouldReturn400() {
        restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new CreateBookingRequest(show.getId(), List.of(otherScreenSeat.getId())))
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("SEAT_SCREEN_MISMATCH");
    }

    @Test
    void createBooking_whenShowNotFound_shouldReturn404() {
        restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new CreateBookingRequest(999999L, List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("SHOW_NOT_FOUND");
    }

    @Test
    void createBooking_whenSeatAlreadyBooked_shouldReturn409AndPreserveOriginalBooking() {
        restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isCreated();

        restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user2Token))
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId(), seatA2.getId())))
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("SEAT_ALREADY_BOOKED");

        assertThat(bookingRepository.count()).isEqualTo(1);
        assertThat(bookingSeatRepository.count()).isEqualTo(1);
    }

    @Test
    void getBookingByIdAndHistory_whenRequestedByOwnerAndOtherUser_shouldEnforceOwnership() {
        BookingResponse created = restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(BookingResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(created).isNotNull();

        // Owner can fetch booking by ID
        BookingResponse fetched = restTestClient.get()
                .uri("/api/bookings/{id}", created.bookingId())
                .headers(h -> h.setBearerAuth(user1Token))
                .exchange()
                .expectStatus().isOk()
                .expectBody(BookingResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(fetched).isNotNull();
        assertThat(fetched.bookingId()).isEqualTo(created.bookingId());

        // Another user cannot read someone else's booking
        restTestClient.get()
                .uri("/api/bookings/{id}", created.bookingId())
                .headers(h -> h.setBearerAuth(user2Token))
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("BOOKING_NOT_FOUND");

        // Owner sees booking in paginated history; other user sees empty page
        PageResponse<BookingResponse> user1History = restTestClient.get()
                .uri("/api/bookings/me")
                .headers(h -> h.setBearerAuth(user1Token))
                .exchange()
                .expectStatus().isOk()
                .expectBody(BOOKING_PAGE_TYPE)
                .returnResult()
                .getResponseBody();
        assertThat(user1History).isNotNull();
        assertThat(user1History.totalElements()).isEqualTo(1);
        assertThat(user1History.content().getFirst().seatIds()).containsExactly(seatA1.getId());

        PageResponse<BookingResponse> user2History = restTestClient.get()
                .uri("/api/bookings/me")
                .headers(h -> h.setBearerAuth(user2Token))
                .exchange()
                .expectStatus().isOk()
                .expectBody(BOOKING_PAGE_TYPE)
                .returnResult()
                .getResponseBody();
        assertThat(user2History).isNotNull();
        assertThat(user2History.totalElements()).isZero();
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

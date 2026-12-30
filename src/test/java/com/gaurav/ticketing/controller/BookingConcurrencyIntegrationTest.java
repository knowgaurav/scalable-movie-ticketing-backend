package com.gaurav.ticketing.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.ticketing.TestcontainersConfig;
import com.gaurav.ticketing.dto.auth.AuthResponse;
import com.gaurav.ticketing.dto.auth.LoginRequest;
import com.gaurav.ticketing.dto.auth.RegisterRequest;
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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class BookingConcurrencyIntegrationTest {

    @LocalServerPort
    private int port;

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
    private Seat seatA3;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();

        Movie movie = movieRepository.saveAndFlush(Movie.create(
                "Dune: Part Two", "Arrakis", "Sci-Fi", "English",
                166, new BigDecimal("350.00"), LocalDate.of(2024, 3, 1)
        ));
        Theater theater = theaterRepository.saveAndFlush(Theater.create("PVR IMAX", "Bengaluru", "Orion Mall"));
        Screen screen = screenRepository.saveAndFlush(Screen.create(theater, "IMAX 1", 120));

        seatA1 = seatRepository.saveAndFlush(Seat.create(screen, "A", "A1", SeatType.VIP));
        seatA2 = seatRepository.saveAndFlush(Seat.create(screen, "A", "A2", SeatType.VIP));
        seatA3 = seatRepository.saveAndFlush(Seat.create(screen, "A", "A3", SeatType.VIP));

        show = movieShowRepository.saveAndFlush(MovieShow.create(
                movie, screen, Instant.now().plus(6, ChronoUnit.HOURS), new BigDecimal("350.00")
        ));
    }

    @Test
    void createBooking_whenTenUsersRaceForSameSeats_shouldAllowExactlyOneAndRejectNineWith409() throws Exception {
        int threads = 10;
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            tokens.add(registerAndLogin("racer" + i + "@example.com", "password123"));
        }

        String payload = """
                {"showId": %d, "seatIds": [%d, %d]}
                """.formatted(show.getId(), seatA1.getId(), seatA2.getId());

        List<Integer> statusCodes = executeConcurrently(tokens, List.of(payload), true);

        long createdCount = statusCodes.stream().filter(code -> code == 201).count();
        long conflictCount = statusCodes.stream().filter(code -> code == 409).count();

        assertThat(createdCount).isEqualTo(1);
        assertThat(conflictCount).isEqualTo(threads - 1);
        assertThat(bookingRepository.count()).isEqualTo(1);
        assertThat(bookingSeatRepository.count()).isEqualTo(2);
    }

    @Test
    void createBooking_whenTwoUsersRaceForOverlappingSeats_shouldAllowExactlyOne() throws Exception {
        String token1 = registerAndLogin("overlap1@example.com", "password123");
        String token2 = registerAndLogin("overlap2@example.com", "password123");

        String payload1 = """
                {"showId": %d, "seatIds": [%d, %d]}
                """.formatted(show.getId(), seatA1.getId(), seatA2.getId());
        String payload2 = """
                {"showId": %d, "seatIds": [%d, %d]}
                """.formatted(show.getId(), seatA2.getId(), seatA3.getId());

        List<Integer> statusCodes = executeConcurrently(List.of(token1, token2), List.of(payload1, payload2), false);

        assertThat(statusCodes).containsExactlyInAnyOrder(201, 409);
        assertThat(bookingRepository.count()).isEqualTo(1);
        assertThat(bookingSeatRepository.count()).isEqualTo(2);
    }

    private List<Integer> executeConcurrently(
            List<String> tokens,
            List<String> payloads,
            boolean sharedPayload
    ) throws Exception {
        int count = tokens.size();
        CountDownLatch readyLatch = new CountDownLatch(count);
        CountDownLatch startLatch = new CountDownLatch(1);
        URI bookingUri = URI.create("http://localhost:" + port + "/api/bookings");

        try (HttpClient httpClient = HttpClient.newHttpClient();
             ExecutorService executor = Executors.newFixedThreadPool(count)) {

            List<Callable<Integer>> tasks = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                String token = tokens.get(i);
                String body = sharedPayload ? payloads.getFirst() : payloads.get(i);
                tasks.add(() -> {
                    HttpRequest request = HttpRequest.newBuilder(bookingUri)
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + token)
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build();
                    readyLatch.countDown();
                    assertThat(startLatch.await(10, TimeUnit.SECONDS)).isTrue();
                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                    return response.statusCode();
                });
            }

            List<Future<Integer>> futures = tasks.stream().map(executor::submit).toList();
            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            List<Integer> statusCodes = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statusCodes.add(future.get(30, TimeUnit.SECONDS));
            }
            return statusCodes;
        }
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

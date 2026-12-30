package com.gaurav.ticketing.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.ticketing.TestcontainersConfig;
import com.gaurav.ticketing.dto.auth.AuthResponse;
import com.gaurav.ticketing.dto.auth.LoginRequest;
import com.gaurav.ticketing.dto.auth.RegisterRequest;
import com.gaurav.ticketing.dto.booking.CreateBookingRequest;
import com.gaurav.ticketing.dto.movie.CreateMovieRequest;
import com.gaurav.ticketing.dto.movie.MovieResponse;
import com.gaurav.ticketing.dto.movie.PatchMoviePriceRequest;
import com.gaurav.ticketing.dto.show.SeatAvailabilityStatus;
import com.gaurav.ticketing.dto.show.SeatHoldRequest;
import com.gaurav.ticketing.dto.show.SeatHoldResponse;
import com.gaurav.ticketing.dto.show.ShowSeatResponse;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class RedisCachingAndSeatHoldIntegrationTest {

    private static final ParameterizedTypeReference<List<ShowSeatResponse>> SEAT_MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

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

    private MovieShow show;
    private Seat seatA1;
    private Seat seatA2;
    private Seat seatA3;
    private String user1Token;
    private String user2Token;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();

        Movie movie = movieRepository.saveAndFlush(Movie.create(
                "Oppenheimer", "Biographical thriller", "Drama", "English",
                180, new BigDecimal("300.00"), LocalDate.of(2023, 7, 21)
        ));
        Theater theater = theaterRepository.saveAndFlush(Theater.create("PVR IMAX", "Bengaluru", "Vega City"));
        Screen screen = screenRepository.saveAndFlush(Screen.create(theater, "IMAX 1", 100));

        seatA1 = seatRepository.saveAndFlush(Seat.create(screen, "A", "A1", SeatType.VIP));
        seatA2 = seatRepository.saveAndFlush(Seat.create(screen, "A", "A2", SeatType.VIP));
        seatA3 = seatRepository.saveAndFlush(Seat.create(screen, "A", "A3", SeatType.VIP));

        show = movieShowRepository.saveAndFlush(MovieShow.create(
                movie, screen, Instant.now().plus(5, ChronoUnit.HOURS), new BigDecimal("300.00")
        ));

        user1Token = registerAndLogin("alice@example.com", "password123");
        user2Token = registerAndLogin("bob@example.com", "password123");
    }

    @Test
    void movieCache_whenFetchedUpdatedAndDeleted_shouldPopulateRefreshAndEvictRedis() {
        MovieResponse created = restTestClient.post()
                .uri("/movies")
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new CreateMovieRequest(
                        "The Prestige", "Rival magicians", "Mystery", "English",
                        130, new BigDecimal("220.50"), LocalDate.of(2006, 10, 20)
                ))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(MovieResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(created).isNotNull();

        String cacheKey = "ticketing:cache:movies::" + created.id();
        assertThat(stringRedisTemplate.hasKey(cacheKey)).isFalse();

        // First GET populates Redis cache
        MovieResponse firstGet = restTestClient.get()
                .uri("/movies/{id}", created.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody(MovieResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(firstGet).isNotNull();
        assertThat(firstGet.price()).isEqualByComparingTo("220.50");
        assertThat(stringRedisTemplate.hasKey(cacheKey)).isTrue();

        // Second GET round-trips BigDecimal, LocalDate, and Instant from Redis cleanly
        MovieResponse cachedGet = restTestClient.get()
                .uri("/movies/{id}", created.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody(MovieResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(cachedGet).isNotNull();
        assertThat(cachedGet.price()).isEqualByComparingTo("220.50");
        assertThat(cachedGet.releaseDate()).isEqualTo(LocalDate.of(2006, 10, 20));

        // PATCH updates Redis cache after DB commit
        restTestClient.patch()
                .uri("/movies/{id}", created.id())
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new PatchMoviePriceRequest(new BigDecimal("275.00")))
                .exchange()
                .expectStatus().isOk();

        MovieResponse updatedGet = restTestClient.get()
                .uri("/movies/{id}", created.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody(MovieResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(updatedGet).isNotNull();
        assertThat(updatedGet.price()).isEqualByComparingTo("275.00");

        // DELETE evicts Redis key
        restTestClient.delete()
                .uri("/movies/{id}", created.id())
                .headers(h -> h.setBearerAuth(user1Token))
                .exchange()
                .expectStatus().isNoContent();

        assertThat(stringRedisTemplate.hasKey(cacheKey)).isFalse();
    }

    @Test
    void seatHoldLifecycle_whenUserHoldsAndBooks_shouldBlockOtherUserAtomicallyAndClearHoldOnCommit() {
        // User 1 holds A1 & A2
        SeatHoldResponse hold = restTestClient.post()
                .uri("/api/shows/{showId}/holds", show.getId())
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new SeatHoldRequest(List.of(seatA1.getId(), seatA2.getId())))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(SeatHoldResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(hold).isNotNull();
        assertThat(hold.seatIds()).containsExactly(seatA1.getId(), seatA2.getId());
        assertThat(hold.expiresAt()).isAfter(Instant.now());

        // Public seat map reflects HELD and AVAILABLE states
        Map<Long, SeatAvailabilityStatus> mapAfterHold = fetchSeatStatuses(show.getId());
        assertThat(mapAfterHold.get(seatA1.getId())).isEqualTo(SeatAvailabilityStatus.HELD);
        assertThat(mapAfterHold.get(seatA2.getId())).isEqualTo(SeatAvailabilityStatus.HELD);
        assertThat(mapAfterHold.get(seatA3.getId())).isEqualTo(SeatAvailabilityStatus.AVAILABLE);

        // User 2 attempts overlapping hold [A2, A3] -> rejected atomically (A3 must stay AVAILABLE!)
        restTestClient.post()
                .uri("/api/shows/{showId}/holds", show.getId())
                .headers(h -> h.setBearerAuth(user2Token))
                .body(new SeatHoldRequest(List.of(seatA2.getId(), seatA3.getId())))
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("SEAT_TEMPORARILY_HELD");

        assertThat(fetchSeatStatuses(show.getId()).get(seatA3.getId())).isEqualTo(SeatAvailabilityStatus.AVAILABLE);

        // User 2 cannot book User 1's held seat directly
        restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user2Token))
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("SEAT_TEMPORARILY_HELD");

        // User 2 cannot release User 1's hold
        restTestClient.method(HttpMethod.DELETE)
                .uri("/api/shows/{showId}/holds", show.getId())
                .headers(h -> h.setBearerAuth(user2Token))
                .body(new SeatHoldRequest(List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isNoContent();
        assertThat(fetchSeatStatuses(show.getId()).get(seatA1.getId())).isEqualTo(SeatAvailabilityStatus.HELD);

        // User 1 confirms booking -> succeeds & clears Redis hold keys after commit
        restTestClient.post()
                .uri("/api/bookings")
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new CreateBookingRequest(show.getId(), List.of(seatA1.getId(), seatA2.getId())))
                .exchange()
                .expectStatus().isCreated();

        Map<Long, SeatAvailabilityStatus> mapAfterBooking = fetchSeatStatuses(show.getId());
        assertThat(mapAfterBooking.get(seatA1.getId())).isEqualTo(SeatAvailabilityStatus.BOOKED);
        assertThat(mapAfterBooking.get(seatA2.getId())).isEqualTo(SeatAvailabilityStatus.BOOKED);
        assertThat(mapAfterBooking.get(seatA3.getId())).isEqualTo(SeatAvailabilityStatus.AVAILABLE);
        assertThat(stringRedisTemplate.hasKey("ticketing:seat-hold:" + show.getId() + ":" + seatA1.getId())).isFalse();
        assertThat(stringRedisTemplate.hasKey("ticketing:seat-hold:" + show.getId() + ":" + seatA2.getId())).isFalse();
    }

    @Test
    void seatHoldRelease_whenOwnerReleases_shouldAllowAnotherUserToHold() {
        restTestClient.post()
                .uri("/api/shows/{showId}/holds", show.getId())
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new SeatHoldRequest(List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isCreated();

        restTestClient.method(HttpMethod.DELETE)
                .uri("/api/shows/{showId}/holds", show.getId())
                .headers(h -> h.setBearerAuth(user1Token))
                .body(new SeatHoldRequest(List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isNoContent();

        assertThat(fetchSeatStatuses(show.getId()).get(seatA1.getId())).isEqualTo(SeatAvailabilityStatus.AVAILABLE);

        restTestClient.post()
                .uri("/api/shows/{showId}/holds", show.getId())
                .headers(h -> h.setBearerAuth(user2Token))
                .body(new SeatHoldRequest(List.of(seatA1.getId())))
                .exchange()
                .expectStatus().isCreated();
    }

    private Map<Long, SeatAvailabilityStatus> fetchSeatStatuses(Long showId) {
        List<ShowSeatResponse> seats = restTestClient.get()
                .uri("/api/shows/{showId}/seats", showId)
                .exchange()
                .expectStatus().isOk()
                .expectBody(SEAT_MAP_TYPE)
                .returnResult()
                .getResponseBody();
        assertThat(seats).isNotNull();
        return seats.stream().collect(Collectors.toMap(ShowSeatResponse::seatId, ShowSeatResponse::status));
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

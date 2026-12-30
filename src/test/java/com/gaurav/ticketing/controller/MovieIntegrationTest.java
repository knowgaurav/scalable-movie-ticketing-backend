package com.gaurav.ticketing.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.ticketing.TestcontainersConfig;
import com.gaurav.ticketing.dto.auth.AuthResponse;
import com.gaurav.ticketing.dto.auth.LoginRequest;
import com.gaurav.ticketing.dto.auth.RegisterRequest;
import com.gaurav.ticketing.dto.common.PageResponse;
import com.gaurav.ticketing.dto.movie.CreateMovieRequest;
import com.gaurav.ticketing.dto.movie.MovieResponse;
import com.gaurav.ticketing.dto.movie.PatchMoviePriceRequest;
import com.gaurav.ticketing.dto.movie.UpdateMovieRequest;
import com.gaurav.ticketing.repository.AppUserRepository;
import com.gaurav.ticketing.repository.MovieRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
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
class MovieIntegrationTest {

    private static final ParameterizedTypeReference<PageResponse<MovieResponse>> MOVIE_PAGE_TYPE =
            new ParameterizedTypeReference<>() {};

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    private String accessToken;

    @BeforeEach
    void setUp() {
        movieRepository.deleteAll();
        appUserRepository.deleteAll();

        restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest("curator@example.com", "password123"))
                .exchange()
                .expectStatus().isCreated();

        AuthResponse auth = restTestClient.post()
                .uri("/api/auth/login")
                .body(new LoginRequest("curator@example.com", "password123"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(AuthResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(auth).isNotNull();
        this.accessToken = auth.accessToken();
    }

    @Test
    void movieCrudLifecycle_whenExecutedEndToEnd_shouldCreateReadUpdatePatchAndDelete() {
        var createRequest = new CreateMovieRequest(
                "Inception", "Dream heist", "Sci-Fi", "English",
                148, new BigDecimal("250.00"), LocalDate.of(2010, 7, 16)
        );

        MovieResponse created = restTestClient.post()
                .uri("/movies")
                .headers(h -> h.setBearerAuth(accessToken))
                .body(createRequest)
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().exists("Location")
                .expectBody(MovieResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(created).isNotNull();
        assertThat(created.id()).isNotNull();
        assertThat(created.title()).isEqualTo("Inception");
        assertThat(created.price()).isEqualByComparingTo("250.00");

        // Public GET without token
        MovieResponse fetched = restTestClient.get()
                .uri("/movies/{id}", created.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody(MovieResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(fetched).isNotNull();
        assertThat(fetched.id()).isEqualTo(created.id());

        var updateRequest = new UpdateMovieRequest(
                "Inception (IMAX)", "Dream heist remastered", "Sci-Fi", "English",
                148, new BigDecimal("320.00"), LocalDate.of(2010, 7, 16)
        );
        MovieResponse updated = restTestClient.put()
                .uri("/movies/{id}", created.id())
                .headers(h -> h.setBearerAuth(accessToken))
                .body(updateRequest)
                .exchange()
                .expectStatus().isOk()
                .expectBody(MovieResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(updated).isNotNull();
        assertThat(updated.title()).isEqualTo("Inception (IMAX)");
        assertThat(updated.price()).isEqualByComparingTo("320.00");

        MovieResponse patched = restTestClient.patch()
                .uri("/movies/{id}", created.id())
                .headers(h -> h.setBearerAuth(accessToken))
                .body(new PatchMoviePriceRequest(new BigDecimal("299.99")))
                .exchange()
                .expectStatus().isOk()
                .expectBody(MovieResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(patched).isNotNull();
        assertThat(patched.price()).isEqualByComparingTo("299.99");

        restTestClient.delete()
                .uri("/movies/{id}", created.id())
                .headers(h -> h.setBearerAuth(accessToken))
                .exchange()
                .expectStatus().isNoContent();

        assertThat(movieRepository.findById(created.id())).isEmpty();
    }

    @Test
    void searchAndFilterMovies_whenQueriedPublicly_shouldReturnMatchingPaginatedResults() {
        createMovie("Inception", new BigDecimal("250.00"));
        createMovie("Interstellar", new BigDecimal("350.00"));
        createMovie("The Dark Knight", new BigDecimal("280.00"));

        PageResponse<MovieResponse> all = restTestClient.get()
                .uri("/movies?page=0&size=2&sort=price,asc")
                .exchange()
                .expectStatus().isOk()
                .expectBody(MOVIE_PAGE_TYPE)
                .returnResult()
                .getResponseBody();
        assertThat(all).isNotNull();
        assertThat(all.totalElements()).isEqualTo(3);
        assertThat(all.content()).extracting(MovieResponse::title)
                .containsExactly("Inception", "The Dark Knight");

        PageResponse<MovieResponse> searched = restTestClient.get()
                .uri("/movies/search?title=in")
                .exchange()
                .expectStatus().isOk()
                .expectBody(MOVIE_PAGE_TYPE)
                .returnResult()
                .getResponseBody();
        assertThat(searched).isNotNull();
        assertThat(searched.content()).extracting(MovieResponse::title)
                .containsExactly("Inception", "Interstellar");

        PageResponse<MovieResponse> filtered = restTestClient.get()
                .uri("/movies/filter?maxPrice=300")
                .exchange()
                .expectStatus().isOk()
                .expectBody(MOVIE_PAGE_TYPE)
                .returnResult()
                .getResponseBody();
        assertThat(filtered).isNotNull();
        assertThat(filtered.content()).extracting(MovieResponse::title)
                .containsExactly("Inception", "The Dark Knight");
    }

    @Test
    void getMovieById_whenMissing_shouldReturn404ProblemDetail() {
        restTestClient.get()
                .uri("/movies/999999")
                .exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("MOVIE_NOT_FOUND");
    }

    @Test
    void getAllMovies_whenInvalidSortField_shouldReturn400ProblemDetail() {
        restTestClient.get()
                .uri("/movies?sort=invalidColumn,asc")
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("INVALID_SORT_FIELD");
    }

    private void createMovie(String title, BigDecimal price) {
        restTestClient.post()
                .uri("/movies")
                .headers(h -> h.setBearerAuth(accessToken))
                .body(new CreateMovieRequest(
                        title, title + " description", "Sci-Fi", "English",
                        150, price, LocalDate.of(2020, 1, 1)
                ))
                .exchange()
                .expectStatus().isCreated();
    }
}

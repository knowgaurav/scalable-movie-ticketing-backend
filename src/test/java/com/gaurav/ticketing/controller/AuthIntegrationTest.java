package com.gaurav.ticketing.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.ticketing.TestcontainersConfig;
import com.gaurav.ticketing.dto.auth.AuthResponse;
import com.gaurav.ticketing.dto.auth.LoginRequest;
import com.gaurav.ticketing.dto.auth.RegisterRequest;
import com.gaurav.ticketing.dto.auth.RegisterResponse;
import com.gaurav.ticketing.dto.movie.CreateMovieRequest;
import com.gaurav.ticketing.repository.AppUserRepository;
import com.gaurav.ticketing.repository.MovieRepository;
import com.gaurav.ticketing.support.DatabaseCleaner;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class AuthIntegrationTest {

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
    }

    @Test
    void register_whenValidRequest_shouldReturn201AndStoreBcryptHash() {
        RegisterResponse response = restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest("Alice@Example.com", "password123"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(RegisterResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(response).isNotNull();
        assertThat(response.id()).isNotNull();
        assertThat(response.email()).isEqualTo("alice@example.com");
        assertThat(response.role()).isEqualTo("USER");

        var saved = appUserRepository.findByEmailIgnoreCase("alice@example.com").orElseThrow();
        assertThat(saved.getPasswordHash())
                .isNotEqualTo("password123")
                .startsWith("$2");
    }

    @Test
    void register_whenDuplicateEmail_shouldReturn409ProblemDetail() {
        restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest("user@example.com", "password123"))
                .exchange()
                .expectStatus().isCreated();

        restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest("USER@example.com", "anotherpass"))
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("EMAIL_ALREADY_REGISTERED");
    }

    @Test
    void register_whenShortPassword_shouldReturn400ValidationProblemDetail() {
        restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest("user@example.com", "short"))
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("VALIDATION_FAILED");

        assertThat(appUserRepository.count()).isZero();
    }

    @Test
    void login_whenValidCredentials_shouldReturnBearerJwt() {
        restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest("user@example.com", "password123"))
                .exchange()
                .expectStatus().isCreated();

        AuthResponse auth = restTestClient.post()
                .uri("/api/auth/login")
                .body(new LoginRequest("user@example.com", "password123"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(AuthResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(auth).isNotNull();
        assertThat(auth.tokenType()).isEqualTo("Bearer");
        assertThat(auth.accessToken()).isNotBlank();
        assertThat(auth.expiresInMs()).isPositive();
    }

    @Test
    void login_whenWrongPassword_shouldReturn401ProblemDetail() {
        restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest("user@example.com", "password123"))
                .exchange()
                .expectStatus().isCreated();

        restTestClient.post()
                .uri("/api/auth/login")
                .body(new LoginRequest("user@example.com", "wrong-password"))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void protectedEndpoints_whenUnauthenticatedOrInvalidToken_shouldReturn401AndNotModifyState() {
        var movieRequest = new CreateMovieRequest(
                "Interstellar", "Space", "Sci-Fi", "English",
                169, new BigDecimal("350.00"), LocalDate.of(2014, 11, 7)
        );

        restTestClient.post()
                .uri("/movies")
                .body(movieRequest)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().valueEquals("WWW-Authenticate", "Bearer");

        restTestClient.post()
                .uri("/movies")
                .headers(h -> h.setBearerAuth("not.a.valid.jwt"))
                .body(movieRequest)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("INVALID_TOKEN");

        assertThat(movieRepository.count()).isZero();
    }

    @Test
    void publicEndpoints_whenAnonymous_shouldAllowAndRejectInvalidSuppliedBearerToken() {
        restTestClient.get()
                .uri("/hello")
                .exchange()
                .expectStatus().isOk();

        restTestClient.get()
                .uri("/movies")
                .exchange()
                .expectStatus().isOk();

        restTestClient.get()
                .uri("/v3/api-docs")
                .exchange()
                .expectStatus().isOk();

        restTestClient.get()
                .uri("/movies")
                .headers(h -> h.setBearerAuth("invalid.token.value"))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("INVALID_TOKEN");
    }
}

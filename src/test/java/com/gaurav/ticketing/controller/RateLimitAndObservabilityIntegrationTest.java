package com.gaurav.ticketing.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.ticketing.TestcontainersConfig;
import com.gaurav.ticketing.dto.auth.AuthResponse;
import com.gaurav.ticketing.dto.auth.LoginRequest;
import com.gaurav.ticketing.dto.auth.RegisterRequest;
import com.gaurav.ticketing.observability.RequestCorrelationFilter;
import com.gaurav.ticketing.support.DatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
@TestPropertySource(properties = {
        "management.prometheus.metrics.export.enabled=true",
        "app.rate-limit.enabled=true",
        "app.rate-limit.auth.limit=3",
        "app.rate-limit.auth.window=30s",
        "app.rate-limit.booking.limit=2",
        "app.rate-limit.booking.window=30s"
})
class RateLimitAndObservabilityIntegrationTest {

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
    }

    @Test
    void requestCorrelation_whenHeaderProvidedOrAbsent_shouldEchoOrGenerateRequestId() {
        restTestClient.get()
                .uri("/hello")
                .header(RequestCorrelationFilter.REQUEST_ID_HEADER, "trace-portfolio-001")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(RequestCorrelationFilter.REQUEST_ID_HEADER, "trace-portfolio-001");

        String generated = restTestClient.get()
                .uri("/hello")
                .exchange()
                .expectStatus().isOk()
                .returnResult(String.class)
                .getResponseHeaders()
                .getFirst(RequestCorrelationFilter.REQUEST_ID_HEADER);

        assertThat(generated).isNotBlank();
    }

    @Test
    void rateLimiting_whenAuthLimitExceeded_shouldReturn429WithRateLimitHeadersAndRetryAfter() {
        var invalidLogin = new LoginRequest("nobody@example.com", "wrong-password");

        for (int remaining = 2; remaining >= 0; remaining--) {
            restTestClient.post()
                    .uri("/api/auth/login")
                    .body(invalidLogin)
                    .exchange()
                    .expectStatus().isUnauthorized()
                    .expectHeader().valueEquals("X-RateLimit-Limit", "3")
                    .expectHeader().valueEquals("X-RateLimit-Remaining", String.valueOf(remaining));
        }

        restTestClient.post()
                .uri("/api/auth/login")
                .body(invalidLogin)
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().valueEquals("X-RateLimit-Limit", "3")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "0")
                .expectHeader().exists("Retry-After")
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("RATE_LIMIT_EXCEEDED");
    }

    @Test
    void observability_whenProbesAndPrometheusCalled_shouldExposeHealthPubliclyAndSecurePrometheus() {
        restTestClient.get()
                .uri("/actuator/health/liveness")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP");

        restTestClient.get()
                .uri("/actuator/health/readiness")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP");

        // Prometheus scrape endpoint must be protected
        restTestClient.get()
                .uri("/actuator/prometheus")
                .exchange()
                .expectStatus().isUnauthorized();

        // Register & login within the 3-request auth limit (2 calls total)
        restTestClient.post()
                .uri("/api/auth/register")
                .body(new RegisterRequest("ops@example.com", "password123"))
                .exchange()
                .expectStatus().isCreated();

        AuthResponse auth = restTestClient.post()
                .uri("/api/auth/login")
                .body(new LoginRequest("ops@example.com", "password123"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(AuthResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(auth).isNotNull();

        String prometheusPayload = restTestClient.get()
                .uri("/actuator/prometheus")
                .headers(h -> h.setBearerAuth(auth.accessToken()))
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(prometheusPayload)
                .contains("ticketing_bookings_confirmed_total")
                .contains("ticketing_bookings_conflicts_total")
                .contains("ticketing_bookings_duration_seconds")
                .contains("ticketing_seat_holds_acquired_total");
    }
}

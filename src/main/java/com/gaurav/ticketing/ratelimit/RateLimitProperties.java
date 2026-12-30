package com.gaurav.ticketing.ratelimit;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        boolean enabled,
        @NotNull @Valid Policy auth,
        @NotNull @Valid Policy booking
) {
    public record Policy(
            @Positive(message = "Rate limit max requests must be positive")
            int limit,

            @NotNull(message = "Rate limit window must be configured")
            Duration window
    ) {
        public Policy {
            if (window != null && (window.compareTo(Duration.ofMillis(1)) < 0 || window.compareTo(Duration.ofDays(1)) > 0)) {
                throw new IllegalArgumentException("Rate limit window must be between 1ms and 1 day");
            }
        }
    }
}

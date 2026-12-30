package com.gaurav.ticketing.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.seat-hold")
public record SeatHoldProperties(
        @NotNull(message = "Seat hold TTL must be configured")
        Duration ttl
) {
    public SeatHoldProperties {
        if (ttl != null && (ttl.isZero() || ttl.isNegative())) {
            throw new IllegalArgumentException("Seat hold TTL must be positive");
        }
    }
}

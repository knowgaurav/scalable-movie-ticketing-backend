package com.gaurav.ticketing.security;

import io.jsonwebtoken.io.Decoders;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        @NotBlank(message = "JWT secret must be configured via JWT_SECRET")
        String secret,

        @Positive(message = "JWT expiration must be positive")
        long expirationMs
) {
    private static final int MIN_KEY_BYTES = 32;

    public JwtProperties {
        if (secret != null && !secret.isBlank()) {
            byte[] decoded;
            try {
                decoded = Decoders.BASE64.decode(secret);
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("JWT secret must be valid Base64", ex);
            }
            if (decoded.length < MIN_KEY_BYTES) {
                throw new IllegalArgumentException(
                        "JWT secret must decode to at least 32 bytes (256 bits) for HS256"
                );
            }
        }
    }

    @Override
    public String toString() {
        return "JwtProperties[secret=***REDACTED***, expirationMs=" + expirationMs + "]";
    }
}

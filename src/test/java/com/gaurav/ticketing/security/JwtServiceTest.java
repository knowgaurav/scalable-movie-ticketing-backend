package com.gaurav.ticketing.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gaurav.ticketing.entity.UserRole;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET =
            "dGVzdC1qd3Qtc2VjcmV0LWtleS1mb3ItYXV0b21hdGVkLXRlc3RzLW9ubHktMjU2Yml0";

    private final JwtService jwtService = new JwtService(new JwtProperties(SECRET, 3_600_000L));

    @Test
    void generateAndValidateAccessToken_whenValid_shouldReturnSubject() {
        var principal = new AppUserPrincipal(1L, "user@example.com", "$2a$12$hash", UserRole.USER);

        String token = jwtService.generateAccessToken(principal);
        String subject = jwtService.validateAccessTokenAndGetSubject(token);

        assertThat(subject).isEqualTo("user@example.com");
    }

    @Test
    void validateAccessToken_whenTampered_shouldThrowJwtException() {
        var principal = new AppUserPrincipal(1L, "user@example.com", "$2a$12$hash", UserRole.USER);
        String token = jwtService.generateAccessToken(principal);
        String tampered = token.substring(0, token.length() - 4) + "AAAA";

        assertThatThrownBy(() -> jwtService.validateAccessTokenAndGetSubject(tampered))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void validateAccessToken_whenExpired_shouldThrowJwtException() {
        var key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET));
        Instant past = Instant.now().minusSeconds(60);
        String expired = Jwts.builder()
                .claims(Map.of("type", "access"))
                .subject("user@example.com")
                .issuedAt(Date.from(past.minusSeconds(60)))
                .expiration(Date.from(past))
                .signWith(key)
                .compact();

        assertThatThrownBy(() -> jwtService.validateAccessTokenAndGetSubject(expired))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void validateAccessToken_whenRefreshTokenType_shouldThrowJwtException() {
        var key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET));
        Instant now = Instant.now();
        String refreshToken = Jwts.builder()
                .claims(Map.of("type", "refresh"))
                .subject("user@example.com")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key)
                .compact();

        assertThatThrownBy(() -> jwtService.validateAccessTokenAndGetSubject(refreshToken))
                .isInstanceOf(JwtException.class);
    }
}

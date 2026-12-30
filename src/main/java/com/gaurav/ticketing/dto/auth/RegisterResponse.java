package com.gaurav.ticketing.dto.auth;

import com.gaurav.ticketing.entity.AppUser;
import java.time.Instant;

public record RegisterResponse(
        Long id,
        String email,
        String role,
        Instant createdAt
) {
    public static RegisterResponse from(AppUser user) {
        return new RegisterResponse(
                user.getId(),
                user.getEmail(),
                user.getRole().name(),
                user.getCreatedAt()
        );
    }
}

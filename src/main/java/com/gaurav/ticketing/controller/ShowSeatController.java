package com.gaurav.ticketing.controller;

import com.gaurav.ticketing.config.OpenApiConfig;
import com.gaurav.ticketing.dto.show.SeatHoldRequest;
import com.gaurav.ticketing.dto.show.SeatHoldResponse;
import com.gaurav.ticketing.dto.show.ShowSeatResponse;
import com.gaurav.ticketing.dto.show.ShowSummaryResponse;
import com.gaurav.ticketing.security.AppUserPrincipal;
import com.gaurav.ticketing.service.SeatHoldService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shows")
@Tag(name = "Show Seats & Holds", description = "Scheduled shows, live seat availability, and Redis TTL temporary seat holds")
public class ShowSeatController {

    private final SeatHoldService seatHoldService;

    public ShowSeatController(SeatHoldService seatHoldService) {
        this.seatHoldService = seatHoldService;
    }

    @GetMapping
    @Operation(summary = "List scheduled movie shows")
    public ResponseEntity<List<ShowSummaryResponse>> listShows() {
        return ResponseEntity.ok(seatHoldService.listShows());
    }

    @GetMapping("/{showId}/seats")
    @Operation(summary = "Get real-time seat availability map for a show (AVAILABLE, HELD, BOOKED)")
    public ResponseEntity<List<ShowSeatResponse>> getShowSeatMap(@PathVariable Long showId) {
        return ResponseEntity.ok(seatHoldService.getShowSeatMap(showId));
    }

    @PostMapping("/{showId}/holds")
    @Operation(
            summary = "Temporarily hold seats in Redis before checkout",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    )
    public ResponseEntity<SeatHoldResponse> holdSeats(
            @PathVariable Long showId,
            @AuthenticationPrincipal AppUserPrincipal principal,
            @Valid @RequestBody SeatHoldRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(seatHoldService.holdSeats(showId, principal.getId(), request));
    }

    @DeleteMapping("/{showId}/holds")
    @Operation(
            summary = "Release temporarily held seats owned by the authenticated user",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    )
    public ResponseEntity<Void> releaseHolds(
            @PathVariable Long showId,
            @AuthenticationPrincipal AppUserPrincipal principal,
            @Valid @RequestBody SeatHoldRequest request
    ) {
        seatHoldService.releaseHolds(showId, request.seatIds(), principal.getId());
        return ResponseEntity.noContent().build();
    }
}

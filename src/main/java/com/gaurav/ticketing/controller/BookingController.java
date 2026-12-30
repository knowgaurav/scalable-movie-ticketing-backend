package com.gaurav.ticketing.controller;

import com.gaurav.ticketing.config.OpenApiConfig;
import com.gaurav.ticketing.dto.booking.BookingResponse;
import com.gaurav.ticketing.dto.booking.CreateBookingRequest;
import com.gaurav.ticketing.dto.common.PageResponse;
import com.gaurav.ticketing.security.AppUserPrincipal;
import com.gaurav.ticketing.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/bookings")
@Tag(name = "Bookings", description = "Concurrency-safe seat booking APIs")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    @Operation(summary = "Create a seat booking for a movie show")
    public ResponseEntity<BookingResponse> createBooking(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @Valid @RequestBody CreateBookingRequest request
    ) {
        BookingResponse created = bookingService.createBooking(principal.getId(), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.bookingId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/me")
    @Operation(summary = "List authenticated user's bookings")
    public ResponseEntity<PageResponse<BookingResponse>> getMyBookings(
            @AuthenticationPrincipal AppUserPrincipal principal,
            Pageable pageable
    ) {
        return ResponseEntity.ok(bookingService.getMyBookings(principal.getId(), pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get booking by ID (owner only)")
    public ResponseEntity<BookingResponse> getBookingById(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(bookingService.getBookingById(principal.getId(), id));
    }
}

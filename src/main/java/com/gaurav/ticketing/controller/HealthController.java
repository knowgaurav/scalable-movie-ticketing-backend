package com.gaurav.ticketing.controller;

import com.gaurav.ticketing.dto.health.HealthResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Health", description = "Service availability endpoints")
public class HealthController {

    private static final String SERVICE_NAME = "scalable-movie-ticketing-backend";

    @GetMapping("/hello")
    @Operation(summary = "Basic liveness check", description = "Returns service status and timestamp.")
    public ResponseEntity<HealthResponse> hello() {
        return ResponseEntity.ok(HealthResponse.up(SERVICE_NAME));
    }
}

package com.gaurav.ticketing.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Health", description = "Service availability endpoints")
public class HealthController {

    @GetMapping("/hello")
    @Operation(summary = "Basic liveness check", description = "Returns service status and timestamp.")
    public ResponseEntity<Map<String, Object>> hello() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "scalable-movie-ticketing-backend",
                "timestamp", Instant.now().toString()
        ));
    }
}

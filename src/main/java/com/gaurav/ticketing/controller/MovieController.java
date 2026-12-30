package com.gaurav.ticketing.controller;

import com.gaurav.ticketing.config.OpenApiConfig;
import com.gaurav.ticketing.dto.common.PageResponse;
import com.gaurav.ticketing.dto.movie.CreateMovieRequest;
import com.gaurav.ticketing.dto.movie.MovieResponse;
import com.gaurav.ticketing.dto.movie.PatchMoviePriceRequest;
import com.gaurav.ticketing.dto.movie.UpdateMovieRequest;
import com.gaurav.ticketing.service.MovieService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/movies")
@Tag(name = "Movies", description = "Movie catalog management and search APIs")
public class MovieController {

    private final MovieService movieService;

    public MovieController(MovieService movieService) {
        this.movieService = movieService;
    }

    @GetMapping
    @Operation(summary = "List movies", description = "Returns a paginated list of movies.")
    public ResponseEntity<PageResponse<MovieResponse>> getAllMovies(Pageable pageable) {
        return ResponseEntity.ok(movieService.getAllMovies(pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get movie by ID")
    public ResponseEntity<MovieResponse> getMovieById(@PathVariable Long id) {
        return ResponseEntity.ok(movieService.getMovieById(id));
    }

    @PostMapping
    @Operation(
            summary = "Create a movie",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    )
    public ResponseEntity<MovieResponse> createMovie(@Valid @RequestBody CreateMovieRequest request) {
        MovieResponse created = movieService.createMovie(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(
            summary = "Update movie details",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    )
    public ResponseEntity<MovieResponse> updateMovie(
            @PathVariable Long id,
            @Valid @RequestBody UpdateMovieRequest request
    ) {
        return ResponseEntity.ok(movieService.updateMovie(id, request));
    }

    @PatchMapping("/{id}")
    @Operation(
            summary = "Update movie price",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    )
    public ResponseEntity<MovieResponse> updateMoviePrice(
            @PathVariable Long id,
            @Valid @RequestBody PatchMoviePriceRequest request
    ) {
        return ResponseEntity.ok(movieService.updateMoviePrice(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(
            summary = "Delete a movie",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    )
    public ResponseEntity<Void> deleteMovie(@PathVariable Long id) {
        movieService.deleteMovie(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/search")
    @Operation(summary = "Search movies by title")
    public ResponseEntity<PageResponse<MovieResponse>> searchMovies(
            @RequestParam String title,
            Pageable pageable
    ) {
        return ResponseEntity.ok(movieService.searchMoviesByTitle(title, pageable));
    }

    @GetMapping("/filter")
    @Operation(summary = "Filter movies by maximum price")
    public ResponseEntity<PageResponse<MovieResponse>> filterMoviesByMaxPrice(
            @RequestParam BigDecimal maxPrice,
            Pageable pageable
    ) {
        return ResponseEntity.ok(movieService.filterMoviesByMaxPrice(maxPrice, pageable));
    }
}

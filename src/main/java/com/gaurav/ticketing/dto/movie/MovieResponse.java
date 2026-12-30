package com.gaurav.ticketing.dto.movie;

import com.gaurav.ticketing.entity.Movie;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record MovieResponse(
        Long id,
        String title,
        String description,
        String genre,
        String language,
        Integer durationMinutes,
        BigDecimal price,
        LocalDate releaseDate,
        Instant createdAt,
        Instant updatedAt
) {
    public static MovieResponse from(Movie movie) {
        return new MovieResponse(
                movie.getId(),
                movie.getTitle(),
                movie.getDescription(),
                movie.getGenre(),
                movie.getLanguage(),
                movie.getDurationMinutes(),
                movie.getPrice(),
                movie.getReleaseDate(),
                movie.getCreatedAt(),
                movie.getUpdatedAt()
        );
    }
}

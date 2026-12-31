package com.gaurav.ticketing.dto.show;

import com.gaurav.ticketing.entity.MovieShow;
import java.math.BigDecimal;
import java.time.Instant;

public record ShowSummaryResponse(
        Long showId,
        Long movieId,
        String movieTitle,
        Long screenId,
        String screenName,
        String theaterName,
        String city,
        Instant showTime,
        BigDecimal price
) {
    public static ShowSummaryResponse from(MovieShow show) {
        return new ShowSummaryResponse(
                show.getId(),
                show.getMovie().getId(),
                show.getMovie().getTitle(),
                show.getScreen().getId(),
                show.getScreen().getName(),
                show.getScreen().getTheater().getName(),
                show.getScreen().getTheater().getCity(),
                show.getShowTime(),
                show.getPrice()
        );
    }
}

package com.gaurav.ticketing.config;

import com.gaurav.ticketing.entity.Movie;
import com.gaurav.ticketing.entity.MovieShow;
import com.gaurav.ticketing.entity.Screen;
import com.gaurav.ticketing.entity.Seat;
import com.gaurav.ticketing.entity.SeatType;
import com.gaurav.ticketing.entity.Theater;
import com.gaurav.ticketing.repository.MovieRepository;
import com.gaurav.ticketing.repository.MovieShowRepository;
import com.gaurav.ticketing.repository.ScreenRepository;
import com.gaurav.ticketing.repository.SeatRepository;
import com.gaurav.ticketing.repository.TheaterRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev")
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    private final MovieRepository movieRepository;
    private final TheaterRepository theaterRepository;
    private final ScreenRepository screenRepository;
    private final SeatRepository seatRepository;
    private final MovieShowRepository movieShowRepository;

    public DevDataSeeder(
            MovieRepository movieRepository,
            TheaterRepository theaterRepository,
            ScreenRepository screenRepository,
            SeatRepository seatRepository,
            MovieShowRepository movieShowRepository
    ) {
        this.movieRepository = movieRepository;
        this.theaterRepository = theaterRepository;
        this.screenRepository = screenRepository;
        this.seatRepository = seatRepository;
        this.movieShowRepository = movieShowRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (movieRepository.count() > 0) {
            return;
        }

        Movie inception = movieRepository.save(Movie.create(
                "Inception",
                "A thief who steals corporate secrets through dream-sharing technology.",
                "Sci-Fi",
                "English",
                148,
                new BigDecimal("250.00"),
                LocalDate.of(2010, 7, 16)
        ));
        Movie interstellar = movieRepository.save(Movie.create(
                "Interstellar",
                "Explorers travel through a wormhole in space to ensure humanity's survival.",
                "Sci-Fi",
                "English",
                169,
                new BigDecimal("350.00"),
                LocalDate.of(2014, 11, 7)
        ));

        Theater theater = theaterRepository.save(
                Theater.create("PVR IMAX", "Bengaluru", "Orion Mall, Rajajinagar")
        );
        Screen screen = screenRepository.save(Screen.create(theater, "IMAX Screen 1", 20));

        List<Seat> seats = new ArrayList<>();
        for (String row : List.of("A", "B")) {
            SeatType type = "A".equals(row) ? SeatType.VIP : SeatType.REGULAR;
            for (int num = 1; num <= 10; num++) {
                seats.add(Seat.create(screen, row, row + num, type));
            }
        }
        seatRepository.saveAll(seats);

        Instant tomorrowEvening = Instant.now().plus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.HOURS);
        movieShowRepository.save(MovieShow.create(inception, screen, tomorrowEvening, new BigDecimal("250.00")));
        movieShowRepository.save(MovieShow.create(
                interstellar, screen, tomorrowEvening.plus(4, ChronoUnit.HOURS), new BigDecimal("350.00")
        ));

        log.info("Seeded dev sample data: 2 movies, 1 theater, 1 screen, 20 seats, 2 shows");
    }
}

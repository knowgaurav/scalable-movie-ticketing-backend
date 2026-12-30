package com.gaurav.ticketing.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gaurav.ticketing.TestcontainersConfig;
import com.gaurav.ticketing.entity.AppUser;
import com.gaurav.ticketing.entity.Booking;
import com.gaurav.ticketing.entity.Movie;
import com.gaurav.ticketing.entity.MovieShow;
import com.gaurav.ticketing.entity.Screen;
import com.gaurav.ticketing.entity.Seat;
import com.gaurav.ticketing.entity.SeatType;
import com.gaurav.ticketing.entity.Theater;
import com.gaurav.ticketing.entity.UserRole;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfig.class)
class TicketingPersistenceTest {

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private TheaterRepository theaterRepository;

    @Autowired
    private ScreenRepository screenRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private MovieShowRepository movieShowRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Test
    void movieRepository_whenSearchingAndFiltering_shouldMatchTitleAndMaxPrice() {
        movieRepository.saveAllAndFlush(List.of(
                Movie.create("Inception", "Dream heist", "Sci-Fi", "English", 148, new BigDecimal("250.00"), LocalDate.of(2010, 7, 16)),
                Movie.create("Interstellar", "Space exploration", "Sci-Fi", "English", 169, new BigDecimal("350.00"), LocalDate.of(2014, 11, 7))
        ));

        var byTitle = movieRepository.findByTitleContainingIgnoreCase("incep", PageRequest.of(0, 10));
        var byPrice = movieRepository.findByPriceLessThanEqual(new BigDecimal("300.00"), PageRequest.of(0, 10));

        assertThat(byTitle.getContent()).extracting(Movie::getTitle).containsExactly("Inception");
        assertThat(byPrice.getContent()).extracting(Movie::getTitle).containsExactly("Inception");
    }

    @Test
    void appUserRepository_whenSavingDuplicateEmail_shouldRejectWithUniqueConstraintViolation() {
        appUserRepository.saveAndFlush(AppUser.create("Alice@Example.com", "$2a$10$hash1", UserRole.USER));

        assertThat(appUserRepository.existsByEmailIgnoreCase("ALICE@example.com")).isTrue();
        assertThatThrownBy(() -> appUserRepository.saveAndFlush(
                AppUser.create("alice@example.com", "$2a$10$hash2", UserRole.USER)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void bookingRepository_whenBookingSameSeatTwiceForSameShow_shouldRejectWithUniqueConstraintViolation() {
        var movie = movieRepository.saveAndFlush(
                Movie.create("Dune", "Arrakis", "Sci-Fi", "English", 155, new BigDecimal("300.00"), LocalDate.of(2021, 10, 22)));
        var theater = theaterRepository.saveAndFlush(Theater.create("PVR IMAX", "Bengaluru", "MG Road"));
        var screen = screenRepository.saveAndFlush(Screen.create(theater, "Screen 1", 100));
        var seatA1 = seatRepository.saveAndFlush(Seat.create(screen, "A", "A1", SeatType.PREMIUM));
        var show = movieShowRepository.saveAndFlush(
                MovieShow.create(movie, screen, Instant.now().plus(2, ChronoUnit.HOURS), new BigDecimal("300.00")));
        var user1 = appUserRepository.saveAndFlush(AppUser.create("user1@example.com", "$2a$10$hash1", UserRole.USER));
        var user2 = appUserRepository.saveAndFlush(AppUser.create("user2@example.com", "$2a$10$hash2", UserRole.USER));

        var firstBooking = Booking.createConfirmed(user1, show, new BigDecimal("300.00"));
        firstBooking.addSeat(seatA1);
        bookingRepository.saveAndFlush(firstBooking);

        assertThat(bookingSeatRepository.existsByShowIdAndSeatIdIn(show.getId(), List.of(seatA1.getId()))).isTrue();
        assertThat(bookingSeatRepository.findBookedSeatIdsByShowId(show.getId())).containsExactly(seatA1.getId());

        var duplicateBooking = Booking.createConfirmed(user2, show, new BigDecimal("300.00"));
        duplicateBooking.addSeat(seatA1);

        assertThatThrownBy(() -> bookingRepository.saveAndFlush(duplicateBooking))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void movieShowRepository_whenFindingByIdForUpdate_shouldAcquirePessimisticLockAndReturnShow() {
        var movie = movieRepository.saveAndFlush(
                Movie.create("Tenet", "Time inversion", "Action", "English", 150, new BigDecimal("280.00"), LocalDate.of(2020, 9, 3)));
        var theater = theaterRepository.saveAndFlush(Theater.create("INOX", "Mumbai", "Nariman Point"));
        var screen = screenRepository.saveAndFlush(Screen.create(theater, "Audi 2", 80));
        var show = movieShowRepository.saveAndFlush(
                MovieShow.create(movie, screen, Instant.now().plus(3, ChronoUnit.HOURS), new BigDecimal("280.00")));

        var lockedShow = movieShowRepository.findByIdForUpdate(show.getId());

        assertThat(lockedShow).isPresent();
        assertThat(lockedShow.get().getPrice()).isEqualByComparingTo("280.00");
    }
}

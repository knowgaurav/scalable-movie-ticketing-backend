package com.gaurav.ticketing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.gaurav.ticketing.dto.booking.BookingResponse;
import com.gaurav.ticketing.dto.booking.CreateBookingRequest;
import com.gaurav.ticketing.entity.AppUser;
import com.gaurav.ticketing.entity.Booking;
import com.gaurav.ticketing.entity.Movie;
import com.gaurav.ticketing.entity.MovieShow;
import com.gaurav.ticketing.entity.Screen;
import com.gaurav.ticketing.entity.Seat;
import com.gaurav.ticketing.entity.SeatType;
import com.gaurav.ticketing.entity.Theater;
import com.gaurav.ticketing.entity.UserRole;
import com.gaurav.ticketing.event.BookingConfirmedEvent;
import com.gaurav.ticketing.exception.BadRequestException;
import com.gaurav.ticketing.exception.ConflictException;
import com.gaurav.ticketing.exception.ResourceNotFoundException;
import com.gaurav.ticketing.observability.BookingMetrics;
import com.gaurav.ticketing.repository.AppUserRepository;
import com.gaurav.ticketing.repository.BookingRepository;
import com.gaurav.ticketing.repository.BookingSeatRepository;
import com.gaurav.ticketing.repository.MovieShowRepository;
import com.gaurav.ticketing.repository.SeatRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @Mock
    private MovieShowRepository movieShowRepository;

    @Mock
    private SeatRepository seatRepository;

    @Mock
    private AppUserRepository appUserRepository;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private BookingSeatRepository bookingSeatRepository;

    @Mock
    private SeatHoldService seatHoldService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        bookingService = new BookingService(
                movieShowRepository,
                seatRepository,
                appUserRepository,
                bookingRepository,
                bookingSeatRepository,
                seatHoldService,
                new BookingMetrics(new SimpleMeterRegistry()),
                eventPublisher
        );
    }

    @Test
    void createBooking_whenValidRequest_shouldLockShowCalculateAmountAndPersist() {
        var screen = createScreen(10L, "Screen 1");
        var show = createShow(100L, screen, new BigDecimal("250.00"));
        var user = createUser(1L, "buyer@example.com");
        var seat1 = createSeat(11L, screen, "A", "A1");
        var seat2 = createSeat(12L, screen, "A", "A2");

        when(movieShowRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(show));
        when(appUserRepository.findById(1L)).thenReturn(Optional.of(user));
        when(seatRepository.findWithScreenByIdIn(Set.of(11L, 12L))).thenReturn(List.of(seat1, seat2));
        when(bookingSeatRepository.existsByShowIdAndSeatIdIn(100L, Set.of(11L, 12L))).thenReturn(false);
        when(bookingRepository.saveAndFlush(any(Booking.class))).thenAnswer(inv -> {
            Booking saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 500L);
            return saved;
        });

        BookingResponse response = bookingService.createBooking(
                1L, new CreateBookingRequest(100L, List.of(11L, 12L))
        );

        assertThat(response.bookingId()).isEqualTo(500L);
        assertThat(response.showId()).isEqualTo(100L);
        assertThat(response.seatIds()).containsExactly(11L, 12L);
        assertThat(response.totalAmount()).isEqualByComparingTo("500.00");
        assertThat(response.status()).isEqualTo("CONFIRMED");
        verify(movieShowRepository).findByIdForUpdate(100L);
        verify(eventPublisher).publishEvent(any(BookingConfirmedEvent.class));
    }

    @Test
    void createBooking_whenDuplicateSeatIds_shouldRejectBeforeLockingShow() {
        var request = new CreateBookingRequest(100L, List.of(11L, 11L));

        assertThatThrownBy(() -> bookingService.createBooking(1L, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Duplicate seat IDs");

        verifyNoInteractions(movieShowRepository, seatRepository, bookingRepository);
    }

    @Test
    void createBooking_whenShowNotFound_shouldThrowResourceNotFoundException() {
        when(movieShowRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.createBooking(1L, new CreateBookingRequest(999L, List.of(1L))))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("999");
    }

    @Test
    void createBooking_whenSeatDoesNotExist_shouldThrowBadRequestException() {
        var screen = createScreen(10L, "Screen 1");
        var show = createShow(100L, screen, new BigDecimal("250.00"));
        var user = createUser(1L, "buyer@example.com");
        var seat1 = createSeat(11L, screen, "A", "A1");

        when(movieShowRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(show));
        when(appUserRepository.findById(1L)).thenReturn(Optional.of(user));
        when(seatRepository.findWithScreenByIdIn(Set.of(11L, 999L))).thenReturn(List.of(seat1));

        assertThatThrownBy(() -> bookingService.createBooking(1L, new CreateBookingRequest(100L, List.of(11L, 999L))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("999");
    }

    @Test
    void createBooking_whenSeatBelongsToDifferentScreen_shouldThrowBadRequestException() {
        var showScreen = createScreen(10L, "Screen 1");
        var otherScreen = createScreen(20L, "Screen 2");
        var show = createShow(100L, showScreen, new BigDecimal("250.00"));
        var user = createUser(1L, "buyer@example.com");
        var wrongSeat = createSeat(21L, otherScreen, "B", "B1");

        when(movieShowRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(show));
        when(appUserRepository.findById(1L)).thenReturn(Optional.of(user));
        when(seatRepository.findWithScreenByIdIn(Set.of(21L))).thenReturn(List.of(wrongSeat));

        assertThatThrownBy(() -> bookingService.createBooking(1L, new CreateBookingRequest(100L, List.of(21L))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("screen");
    }

    @Test
    void createBooking_whenSeatAlreadyBooked_shouldThrowConflictException() {
        var screen = createScreen(10L, "Screen 1");
        var show = createShow(100L, screen, new BigDecimal("250.00"));
        var user = createUser(1L, "buyer@example.com");
        var seat1 = createSeat(11L, screen, "A", "A1");

        when(movieShowRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(show));
        when(appUserRepository.findById(1L)).thenReturn(Optional.of(user));
        when(seatRepository.findWithScreenByIdIn(Set.of(11L))).thenReturn(List.of(seat1));
        when(bookingSeatRepository.existsByShowIdAndSeatIdIn(100L, Set.of(11L))).thenReturn(true);

        assertThatThrownBy(() -> bookingService.createBooking(1L, new CreateBookingRequest(100L, List.of(11L))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already booked");
    }

    @Test
    void createBooking_whenSeatHeldByAnotherUser_shouldThrowConflictException() {
        var screen = createScreen(10L, "Screen 1");
        var show = createShow(100L, screen, new BigDecimal("250.00"));
        var user = createUser(1L, "buyer@example.com");
        var seat1 = createSeat(11L, screen, "A", "A1");

        when(movieShowRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(show));
        when(appUserRepository.findById(1L)).thenReturn(Optional.of(user));
        when(seatRepository.findWithScreenByIdIn(Set.of(11L))).thenReturn(List.of(seat1));
        when(bookingSeatRepository.existsByShowIdAndSeatIdIn(100L, Set.of(11L))).thenReturn(false);
        doThrow(new ConflictException("SEAT_TEMPORARILY_HELD", "Held by another user"))
                .when(seatHoldService).assertNoSeatsHeldByAnotherUser(100L, Set.of(11L), 1L);

        assertThatThrownBy(() -> bookingService.createBooking(1L, new CreateBookingRequest(100L, List.of(11L))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Held by another user");
    }

    @Test
    void createBooking_whenDatabaseUniqueConstraintTriggered_shouldTranslateToConflictException() {
        var screen = createScreen(10L, "Screen 1");
        var show = createShow(100L, screen, new BigDecimal("250.00"));
        var user = createUser(1L, "buyer@example.com");
        var seat1 = createSeat(11L, screen, "A", "A1");

        when(movieShowRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(show));
        when(appUserRepository.findById(1L)).thenReturn(Optional.of(user));
        when(seatRepository.findWithScreenByIdIn(Set.of(11L))).thenReturn(List.of(seat1));
        when(bookingSeatRepository.existsByShowIdAndSeatIdIn(100L, Set.of(11L))).thenReturn(false);
        when(bookingRepository.saveAndFlush(any(Booking.class)))
                .thenThrow(new DataIntegrityViolationException("uk_booking_seats_show_seat"));

        assertThatThrownBy(() -> bookingService.createBooking(1L, new CreateBookingRequest(100L, List.of(11L))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already booked");
    }

    @Test
    void getBookingById_whenNotFoundOrDifferentOwner_shouldThrowResourceNotFoundException() {
        when(bookingRepository.findWithDetailsByIdAndUserId(500L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.getBookingById(2L, 500L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private Screen createScreen(Long id, String name) {
        Theater theater = Theater.create("PVR", "Bengaluru", "MG Road");
        Screen screen = Screen.create(theater, name, 50);
        ReflectionTestUtils.setField(screen, "id", id);
        return screen;
    }

    private MovieShow createShow(Long id, Screen screen, BigDecimal price) {
        Movie movie = Movie.create("Inception", "Dream", "Sci-Fi", "English", 148, price, LocalDate.of(2010, 7, 16));
        MovieShow show = MovieShow.create(movie, screen, Instant.now().plusSeconds(3600), price);
        ReflectionTestUtils.setField(show, "id", id);
        return show;
    }

    private Seat createSeat(Long id, Screen screen, String row, String number) {
        Seat seat = Seat.create(screen, row, number, SeatType.REGULAR);
        ReflectionTestUtils.setField(seat, "id", id);
        return seat;
    }

    private AppUser createUser(Long id, String email) {
        AppUser user = AppUser.create(email, "$2a$12$hash", UserRole.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}

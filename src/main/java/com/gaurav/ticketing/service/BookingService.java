package com.gaurav.ticketing.service;

import com.gaurav.ticketing.dto.booking.BookingResponse;
import com.gaurav.ticketing.dto.booking.CreateBookingRequest;
import com.gaurav.ticketing.dto.common.PageResponse;
import com.gaurav.ticketing.entity.AppUser;
import com.gaurav.ticketing.entity.Booking;
import com.gaurav.ticketing.entity.BookingSeat;
import com.gaurav.ticketing.entity.MovieShow;
import com.gaurav.ticketing.entity.Seat;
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
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@Transactional(readOnly = true)
public class BookingService {

    private final MovieShowRepository movieShowRepository;
    private final SeatRepository seatRepository;
    private final AppUserRepository appUserRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final SeatHoldService seatHoldService;
    private final BookingMetrics bookingMetrics;
    private final ApplicationEventPublisher eventPublisher;

    public BookingService(
            MovieShowRepository movieShowRepository,
            SeatRepository seatRepository,
            AppUserRepository appUserRepository,
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            SeatHoldService seatHoldService,
            BookingMetrics bookingMetrics,
            ApplicationEventPublisher eventPublisher
    ) {
        this.movieShowRepository = movieShowRepository;
        this.seatRepository = seatRepository;
        this.appUserRepository = appUserRepository;
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.seatHoldService = seatHoldService;
        this.bookingMetrics = bookingMetrics;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public BookingResponse createBooking(Long userId, CreateBookingRequest request) {
        return bookingMetrics.recordBookingDuration(() -> executeCreateBooking(userId, request));
    }

    private BookingResponse executeCreateBooking(Long userId, CreateBookingRequest request) {
        List<Long> requestedSeatIds = request.seatIds();
        Set<Long> uniqueSeatIds = new LinkedHashSet<>(requestedSeatIds);
        if (uniqueSeatIds.size() != requestedSeatIds.size()) {
            throw new BadRequestException(
                    "DUPLICATE_SEAT_IDS",
                    "Duplicate seat IDs are not allowed in a booking request"
            );
        }

        // Acquire PESSIMISTIC_WRITE lock on the show row to serialize concurrent bookings for the same show
        MovieShow show = movieShowRepository.findByIdForUpdate(request.showId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "SHOW_NOT_FOUND",
                        "Show not found with id: " + request.showId()
                ));

        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "USER_NOT_FOUND",
                        "User not found with id: " + userId
                ));

        List<Seat> seats = seatRepository.findWithScreenByIdIn(uniqueSeatIds);
        if (seats.size() != uniqueSeatIds.size()) {
            Set<Long> foundIds = seats.stream().map(Seat::getId).collect(Collectors.toSet());
            List<Long> missingIds = uniqueSeatIds.stream()
                    .filter(id -> !foundIds.contains(id))
                    .toList();
            throw new BadRequestException(
                    "INVALID_SEAT_IDS",
                    "One or more requested seat IDs do not exist: " + missingIds
            );
        }

        Long showScreenId = show.getScreen().getId();
        boolean allSeatsBelongToShowScreen = seats.stream()
                .allMatch(seat -> seat.getScreen().getId().equals(showScreenId));
        if (!allSeatsBelongToShowScreen) {
            throw new BadRequestException(
                    "SEAT_SCREEN_MISMATCH",
                    "Selected seats do not belong to the show's screen"
            );
        }

        if (bookingSeatRepository.existsByShowIdAndSeatIdIn(show.getId(), uniqueSeatIds)) {
            bookingMetrics.incrementAlreadyBookedConflict();
            throw new ConflictException(
                    "SEAT_ALREADY_BOOKED",
                    "One or more selected seats are already booked for this show"
            );
        }

        try {
            seatHoldService.assertNoSeatsHeldByAnotherUser(show.getId(), uniqueSeatIds, userId);
        } catch (ConflictException ex) {
            bookingMetrics.incrementTemporarilyHeldConflict();
            throw ex;
        }

        BigDecimal totalAmount = show.getPrice().multiply(BigDecimal.valueOf(seats.size()));
        Booking booking = Booking.createConfirmed(user, show, totalAmount);
        seats.stream()
                .sorted(Comparator.comparing(Seat::getId))
                .forEach(booking::addSeat);

        try {
            Booking saved = bookingRepository.saveAndFlush(booking);
            bookingMetrics.incrementBookingsCreated();
            releaseHoldsAfterCommit(show.getId(), uniqueSeatIds, userId);
            eventPublisher.publishEvent(BookingConfirmedEvent.from(saved, user.getEmail()));
            return BookingResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            bookingMetrics.incrementAlreadyBookedConflict();
            throw new ConflictException(
                    "SEAT_ALREADY_BOOKED",
                    "One or more selected seats are already booked for this show"
            );
        }
    }

    private void releaseHoldsAfterCommit(Long showId, Set<Long> seatIds, Long userId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    seatHoldService.releaseHolds(showId, seatIds, userId);
                }
            });
        } else {
            seatHoldService.releaseHolds(showId, seatIds, userId);
        }
    }

    public BookingResponse getBookingById(Long userId, Long bookingId) {
        Booking booking = bookingRepository.findWithDetailsByIdAndUserId(bookingId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "BOOKING_NOT_FOUND",
                        "Booking not found with id: " + bookingId
                ));
        return BookingResponse.from(booking);
    }

    public PageResponse<BookingResponse> getMyBookings(Long userId, Pageable pageable) {
        Pageable safePageable = pageable != null && pageable.isPaged()
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())
                : PageRequest.of(0, 20);

        Page<Booking> bookingsPage = bookingRepository.findByUserIdOrderByBookedAtDescIdDesc(userId, safePageable);
        if (bookingsPage.isEmpty()) {
            return PageResponse.from(bookingsPage.map(BookingResponse::from));
        }

        List<Long> bookingIds = bookingsPage.getContent().stream()
                .map(Booking::getId)
                .toList();

        // Batch fetch booking seats + seat details in a single query to avoid N+1
        Map<Long, List<BookingSeat>> seatsByBookingId = bookingSeatRepository.findWithSeatByBookingIdIn(bookingIds)
                .stream()
                .collect(Collectors.groupingBy(bs -> bs.getBooking().getId()));

        Page<BookingResponse> responsePage = bookingsPage.map(booking ->
                BookingResponse.from(booking, seatsByBookingId.getOrDefault(booking.getId(), List.of()))
        );
        return PageResponse.from(responsePage);
    }
}

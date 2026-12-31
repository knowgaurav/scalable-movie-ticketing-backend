package com.gaurav.ticketing.service;

import com.gaurav.ticketing.config.SeatHoldProperties;
import com.gaurav.ticketing.dto.show.SeatAvailabilityStatus;
import com.gaurav.ticketing.dto.show.SeatHoldRequest;
import com.gaurav.ticketing.dto.show.SeatHoldResponse;
import com.gaurav.ticketing.dto.show.ShowSeatResponse;
import com.gaurav.ticketing.dto.show.ShowSummaryResponse;
import com.gaurav.ticketing.entity.MovieShow;
import com.gaurav.ticketing.entity.Seat;
import com.gaurav.ticketing.exception.BadRequestException;
import com.gaurav.ticketing.exception.ConflictException;
import com.gaurav.ticketing.exception.ResourceNotFoundException;
import com.gaurav.ticketing.observability.BookingMetrics;
import com.gaurav.ticketing.repository.BookingSeatRepository;
import com.gaurav.ticketing.repository.MovieShowRepository;
import com.gaurav.ticketing.repository.SeatRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SeatHoldService {

    private static final String HOLD_KEY_PREFIX = "ticketing:seat-hold:";

    private static final DefaultRedisScript<Long> ACQUIRE_HOLD_SCRIPT = new DefaultRedisScript<>("""
            for i = 1, #KEYS do
                local holder = redis.call('GET', KEYS[i])
                if holder and holder ~= ARGV[1] then
                    return 0
                end
            end
            for i = 1, #KEYS do
                redis.call('SET', KEYS[i], ARGV[1], 'PX', tonumber(ARGV[2]))
            end
            return 1
            """, Long.class);

    private static final DefaultRedisScript<Long> RELEASE_HOLD_SCRIPT = new DefaultRedisScript<>("""
            local released = 0
            for i = 1, #KEYS do
                if redis.call('GET', KEYS[i]) == ARGV[1] then
                    redis.call('DEL', KEYS[i])
                    released = released + 1
                end
            end
            return released
            """, Long.class);

    private final StringRedisTemplate stringRedisTemplate;
    private final MovieShowRepository movieShowRepository;
    private final SeatRepository seatRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final BookingMetrics bookingMetrics;
    private final Duration holdTtl;

    public SeatHoldService(
            StringRedisTemplate stringRedisTemplate,
            MovieShowRepository movieShowRepository,
            SeatRepository seatRepository,
            BookingSeatRepository bookingSeatRepository,
            SeatHoldProperties seatHoldProperties,
            BookingMetrics bookingMetrics
    ) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.movieShowRepository = movieShowRepository;
        this.seatRepository = seatRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.bookingMetrics = bookingMetrics;
        this.holdTtl = seatHoldProperties.ttl();
    }

    @Transactional(readOnly = true)
    public SeatHoldResponse holdSeats(Long showId, Long userId, SeatHoldRequest request) {
        List<Long> requestedSeatIds = request.seatIds();
        Set<Long> uniqueSeatIds = new LinkedHashSet<>(requestedSeatIds);
        if (uniqueSeatIds.size() != requestedSeatIds.size()) {
            throw new BadRequestException(
                    "DUPLICATE_SEAT_IDS",
                    "Duplicate seat IDs are not allowed in a seat hold request"
            );
        }

        MovieShow show = movieShowRepository.findById(showId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "SHOW_NOT_FOUND",
                        "Show not found with id: " + showId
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

        Long screenId = show.getScreen().getId();
        boolean allOnScreen = seats.stream().allMatch(seat -> seat.getScreen().getId().equals(screenId));
        if (!allOnScreen) {
            throw new BadRequestException(
                    "SEAT_SCREEN_MISMATCH",
                    "Selected seats do not belong to the show's screen"
            );
        }

        if (bookingSeatRepository.existsByShowIdAndSeatIdIn(showId, uniqueSeatIds)) {
            throw new ConflictException(
                    "SEAT_ALREADY_BOOKED",
                    "One or more selected seats are already booked for this show"
            );
        }

        List<Long> sortedSeatIds = uniqueSeatIds.stream().sorted().toList();
        List<String> keys = sortedSeatIds.stream()
                .map(seatId -> holdKey(showId, seatId))
                .toList();

        Long acquired = stringRedisTemplate.execute(
                ACQUIRE_HOLD_SCRIPT,
                keys,
                String.valueOf(userId),
                String.valueOf(holdTtl.toMillis())
        );

        if (!Long.valueOf(1L).equals(acquired)) {
            bookingMetrics.incrementSeatHoldsRejected();
            throw new ConflictException(
                    "SEAT_TEMPORARILY_HELD",
                    "One or more selected seats are currently held by another user"
            );
        }

        bookingMetrics.incrementSeatHoldsAcquired();
        return new SeatHoldResponse(showId, sortedSeatIds, Instant.now().plus(holdTtl));
    }

    public void releaseHolds(Long showId, Collection<Long> seatIds, Long userId) {
        if (seatIds == null || seatIds.isEmpty()) {
            return;
        }
        List<String> keys = seatIds.stream()
                .distinct()
                .sorted()
                .map(seatId -> holdKey(showId, seatId))
                .toList();

        stringRedisTemplate.execute(RELEASE_HOLD_SCRIPT, keys, String.valueOf(userId));
    }

    public void assertNoSeatsHeldByAnotherUser(Long showId, Collection<Long> seatIds, Long userId) {
        if (seatIds == null || seatIds.isEmpty()) {
            return;
        }
        List<String> keys = seatIds.stream()
                .distinct()
                .sorted()
                .map(seatId -> holdKey(showId, seatId))
                .toList();

        List<String> holders = stringRedisTemplate.opsForValue().multiGet(keys);
        if (holders == null) {
            return;
        }

        String currentUser = String.valueOf(userId);
        for (String holder : holders) {
            if (holder != null && !holder.equals(currentUser)) {
                throw new ConflictException(
                        "SEAT_TEMPORARILY_HELD",
                        "One or more selected seats are currently held by another user"
                );
            }
        }
    }

    @Transactional(readOnly = true)
    public List<ShowSummaryResponse> listShows() {
        return movieShowRepository.findAllWithDetailsOrderByShowTimeAsc().stream()
                .map(ShowSummaryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ShowSeatResponse> getShowSeatMap(Long showId) {
        MovieShow show = movieShowRepository.findById(showId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "SHOW_NOT_FOUND",
                        "Show not found with id: " + showId
                ));

        List<Seat> seats = seatRepository.findByScreenIdOrderByRowLabelAscSeatNumberAsc(show.getScreen().getId());
        if (seats.isEmpty()) {
            return List.of();
        }

        Set<Long> bookedSeatIds = bookingSeatRepository.findBookedSeatIdsByShowId(showId);
        List<String> keys = seats.stream()
                .map(seat -> holdKey(showId, seat.getId()))
                .toList();
        List<String> holders = stringRedisTemplate.opsForValue().multiGet(keys);

        List<ShowSeatResponse> seatMap = new ArrayList<>(seats.size());
        for (int i = 0; i < seats.size(); i++) {
            Seat seat = seats.get(i);
            SeatAvailabilityStatus status;
            if (bookedSeatIds.contains(seat.getId())) {
                status = SeatAvailabilityStatus.BOOKED;
            } else if (holders != null && i < holders.size() && holders.get(i) != null) {
                status = SeatAvailabilityStatus.HELD;
            } else {
                status = SeatAvailabilityStatus.AVAILABLE;
            }
            seatMap.add(ShowSeatResponse.from(seat, status));
        }
        return seatMap;
    }

    static String holdKey(Long showId, Long seatId) {
        return HOLD_KEY_PREFIX + showId + ":" + seatId;
    }
}

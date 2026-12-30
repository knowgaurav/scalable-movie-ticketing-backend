package com.gaurav.ticketing.repository;

import com.gaurav.ticketing.entity.Booking;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @EntityGraph(attributePaths = {"bookingSeats", "bookingSeats.seat", "show"})
    Optional<Booking> findWithDetailsByIdAndUserId(Long id, Long userId);

    Page<Booking> findByUserIdOrderByBookedAtDescIdDesc(Long userId, Pageable pageable);
}

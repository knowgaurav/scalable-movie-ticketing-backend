package com.gaurav.ticketing.repository;

import com.gaurav.ticketing.entity.BookingSeat;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingSeatRepository extends JpaRepository<BookingSeat, Long> {

    List<BookingSeat> findByShowIdAndSeatIdIn(Long showId, Collection<Long> seatIds);

    boolean existsByShowIdAndSeatIdIn(Long showId, Collection<Long> seatIds);

    @Query("select bs.seat.id from BookingSeat bs where bs.show.id = :showId")
    Set<Long> findBookedSeatIdsByShowId(@Param("showId") Long showId);

    @Query("""
            select bs
            from BookingSeat bs
            join fetch bs.seat
            where bs.booking.id in :bookingIds
            order by bs.seat.id asc
            """)
    List<BookingSeat> findWithSeatByBookingIdIn(@Param("bookingIds") Collection<Long> bookingIds);
}

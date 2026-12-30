package com.gaurav.ticketing.repository;

import com.gaurav.ticketing.entity.Seat;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findByScreenIdOrderByRowLabelAscSeatNumberAsc(Long screenId);

    List<Seat> findByIdIn(Collection<Long> ids);
}

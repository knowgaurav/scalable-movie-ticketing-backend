package com.gaurav.ticketing.repository;

import com.gaurav.ticketing.entity.Seat;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findByScreenIdOrderByRowLabelAscSeatNumberAsc(Long screenId);

    List<Seat> findByIdIn(Collection<Long> ids);

    @Query("select s from Seat s join fetch s.screen where s.id in :ids")
    List<Seat> findWithScreenByIdIn(@Param("ids") Collection<Long> ids);
}

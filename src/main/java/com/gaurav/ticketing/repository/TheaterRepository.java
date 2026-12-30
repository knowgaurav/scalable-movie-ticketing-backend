package com.gaurav.ticketing.repository;

import com.gaurav.ticketing.entity.Theater;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TheaterRepository extends JpaRepository<Theater, Long> {

    List<Theater> findByCityIgnoreCaseOrderByNameAsc(String city);
}

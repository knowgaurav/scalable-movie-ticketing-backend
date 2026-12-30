package com.gaurav.ticketing.repository;

import com.gaurav.ticketing.entity.Screen;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScreenRepository extends JpaRepository<Screen, Long> {

    List<Screen> findByTheaterIdOrderByNameAsc(Long theaterId);
}

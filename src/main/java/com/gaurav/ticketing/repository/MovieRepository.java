package com.gaurav.ticketing.repository;

import com.gaurav.ticketing.entity.Movie;
import java.math.BigDecimal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MovieRepository extends JpaRepository<Movie, Long> {

    Page<Movie> findByTitleContainingIgnoreCase(String title, Pageable pageable);

    Page<Movie> findByPriceLessThanEqual(BigDecimal maxPrice, Pageable pageable);
}

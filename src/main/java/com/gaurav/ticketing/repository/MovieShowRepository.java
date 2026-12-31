package com.gaurav.ticketing.repository;

import com.gaurav.ticketing.entity.MovieShow;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MovieShowRepository extends JpaRepository<MovieShow, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from MovieShow s where s.id = :id")
    Optional<MovieShow> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select s
            from MovieShow s
            join fetch s.movie
            join fetch s.screen sc
            join fetch sc.theater
            order by s.showTime asc, s.id asc
            """)
    List<MovieShow> findAllWithDetailsOrderByShowTimeAsc();

    Page<MovieShow> findByMovieIdOrderByShowTimeAsc(Long movieId, Pageable pageable);

    boolean existsByMovieId(Long movieId);
}

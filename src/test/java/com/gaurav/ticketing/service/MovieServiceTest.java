package com.gaurav.ticketing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gaurav.ticketing.dto.movie.CreateMovieRequest;
import com.gaurav.ticketing.dto.movie.MovieResponse;
import com.gaurav.ticketing.dto.movie.PatchMoviePriceRequest;
import com.gaurav.ticketing.dto.movie.UpdateMovieRequest;
import com.gaurav.ticketing.entity.Movie;
import com.gaurav.ticketing.exception.BadRequestException;
import com.gaurav.ticketing.exception.ConflictException;
import com.gaurav.ticketing.exception.ResourceNotFoundException;
import com.gaurav.ticketing.repository.MovieRepository;
import com.gaurav.ticketing.repository.MovieShowRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class MovieServiceTest {

    @Mock
    private MovieRepository movieRepository;

    @Mock
    private MovieShowRepository movieShowRepository;

    @InjectMocks
    private MovieService movieService;

    @Test
    void createMovie_whenValidRequest_shouldSaveAndReturnResponse() {
        var request = new CreateMovieRequest(
                "Inception", "Dream heist", "Sci-Fi", "English",
                148, new BigDecimal("250.00"), LocalDate.of(2010, 7, 16)
        );
        when(movieRepository.save(any(Movie.class))).thenAnswer(inv -> inv.getArgument(0));

        MovieResponse result = movieService.createMovie(request);

        assertThat(result.title()).isEqualTo("Inception");
        assertThat(result.price()).isEqualByComparingTo("250.00");
        verify(movieRepository).save(any(Movie.class));
    }

    @Test
    void getMovieById_whenMovieNotFound_shouldThrowResourceNotFoundException() {
        when(movieRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> movieService.getMovieById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");
    }

    @Test
    void updateMovie_whenMovieExists_shouldUpdateAndReturnResponse() {
        Movie existing = Movie.create(
                "Old Title", "Old desc", "Drama", "English",
                120, new BigDecimal("200.00"), LocalDate.of(2020, 1, 1)
        );
        when(movieRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(movieRepository.save(existing)).thenReturn(existing);

        var request = new UpdateMovieRequest(
                "New Title", "Updated desc", "Action", "English",
                135, new BigDecimal("275.00"), LocalDate.of(2021, 5, 10)
        );

        MovieResponse updated = movieService.updateMovie(1L, request);

        assertThat(updated.title()).isEqualTo("New Title");
        assertThat(updated.genre()).isEqualTo("Action");
        assertThat(updated.price()).isEqualByComparingTo("275.00");
    }

    @Test
    void updateMoviePrice_whenMovieExists_shouldUpdatePrice() {
        Movie existing = Movie.create(
                "Dune", "Arrakis", "Sci-Fi", "English",
                155, new BigDecimal("300.00"), LocalDate.of(2021, 10, 22)
        );
        when(movieRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(movieRepository.save(existing)).thenReturn(existing);

        MovieResponse updated = movieService.updateMoviePrice(1L, new PatchMoviePriceRequest(new BigDecimal("320.50")));

        assertThat(updated.price()).isEqualByComparingTo("320.50");
    }

    @Test
    void deleteMovie_whenMovieHasShows_shouldThrowConflictException() {
        Movie existing = Movie.create(
                "Dune", "Arrakis", "Sci-Fi", "English",
                155, new BigDecimal("300.00"), LocalDate.of(2021, 10, 22)
        );
        when(movieRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(movieShowRepository.existsByMovieId(1L)).thenReturn(true);

        assertThatThrownBy(() -> movieService.deleteMovie(1L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("scheduled shows");

        verify(movieRepository, never()).delete(any());
    }

    @Test
    void deleteMovie_whenNoShowsExist_shouldDeleteMovie() {
        Movie existing = Movie.create(
                "Dune", "Arrakis", "Sci-Fi", "English",
                155, new BigDecimal("300.00"), LocalDate.of(2021, 10, 22)
        );
        when(movieRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(movieShowRepository.existsByMovieId(1L)).thenReturn(false);

        movieService.deleteMovie(1L);

        verify(movieRepository).delete(existing);
    }

    @Test
    void searchMoviesByTitle_whenBlankTitle_shouldThrowBadRequestException() {
        assertThatThrownBy(() -> movieService.searchMoviesByTitle("   ", PageRequest.of(0, 10)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void filterMoviesByMaxPrice_whenNonPositivePrice_shouldThrowBadRequestException() {
        assertThatThrownBy(() -> movieService.filterMoviesByMaxPrice(BigDecimal.ZERO, PageRequest.of(0, 10)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void getAllMovies_whenUnsupportedSortField_shouldThrowBadRequestException() {
        var invalidSort = PageRequest.of(0, 10, Sort.by("unknownField"));

        assertThatThrownBy(() -> movieService.getAllMovies(invalidSort))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("unknownField");
    }
}

package com.gaurav.ticketing.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gaurav.ticketing.dto.movie.MovieResponse;
import com.gaurav.ticketing.exception.GlobalExceptionHandler;
import com.gaurav.ticketing.exception.ResourceNotFoundException;
import com.gaurav.ticketing.service.MovieService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MovieController.class)
@Import(GlobalExceptionHandler.class)
class MovieControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MovieService movieService;

    @Test
    @WithMockUser
    void createMovie_whenValidPayload_shouldReturn201WithLocationHeader() throws Exception {
        var response = new MovieResponse(
                10L, "Inception", "Dream heist", "Sci-Fi", "English",
                148, new BigDecimal("250.00"), LocalDate.of(2010, 7, 16),
                Instant.now(), Instant.now()
        );
        when(movieService.createMovie(any())).thenReturn(response);

        mockMvc.perform(post("/movies")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Inception",
                                  "description": "Dream heist",
                                  "genre": "Sci-Fi",
                                  "language": "English",
                                  "durationMinutes": 148,
                                  "price": 250.00,
                                  "releaseDate": "2010-07-16"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/movies/10"))
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.title").value("Inception"))
                .andExpect(jsonPath("$.price").value(250.00));
    }

    @Test
    void createMovie_whenAnonymous_shouldReturn401() throws Exception {
        mockMvc.perform(post("/movies")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Inception",
                                  "genre": "Sci-Fi",
                                  "language": "English",
                                  "durationMinutes": 148,
                                  "price": 250.00
                                }
                                """))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(movieService);
    }

    @Test
    @WithMockUser
    void createMovie_whenInvalidPayload_shouldReturn400ProblemDetailWithViolations() throws Exception {
        mockMvc.perform(post("/movies")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "",
                                  "genre": "",
                                  "language": "English",
                                  "durationMinutes": -10,
                                  "price": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations").isArray());
    }

    @Test
    @WithMockUser
    void getMovieById_whenNotFound_shouldReturn404ProblemDetail() throws Exception {
        when(movieService.getMovieById(999L))
                .thenThrow(new ResourceNotFoundException("MOVIE_NOT_FOUND", "Movie not found with id: 999"));

        mockMvc.perform(get("/movies/999"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("MOVIE_NOT_FOUND"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @WithMockUser
    void deleteMovie_whenSuccessful_shouldReturn204NoContent() throws Exception {
        doNothing().when(movieService).deleteMovie(10L);

        mockMvc.perform(delete("/movies/10").with(csrf()))
                .andExpect(status().isNoContent());
    }
}

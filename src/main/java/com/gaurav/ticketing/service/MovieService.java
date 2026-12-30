package com.gaurav.ticketing.service;

import com.gaurav.ticketing.config.RedisConfig;
import com.gaurav.ticketing.dto.common.PageResponse;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class MovieService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "title", "price", "releaseDate", "durationMinutes", "createdAt"
    );

    private final MovieRepository movieRepository;
    private final MovieShowRepository movieShowRepository;

    public MovieService(MovieRepository movieRepository, MovieShowRepository movieShowRepository) {
        this.movieRepository = movieRepository;
        this.movieShowRepository = movieShowRepository;
    }

    @Cacheable(
            cacheNames = RedisConfig.MOVIES_CATALOG_CACHE,
            key = "#pageable != null && #pageable.isPaged() ? 'all:' + #pageable.pageNumber + ':' + #pageable.pageSize + ':' + #pageable.sort.toString() : 'all:default'"
    )
    public PageResponse<MovieResponse> getAllMovies(Pageable pageable) {
        Pageable safePageable = sanitizePageable(pageable, Sort.by(Sort.Direction.ASC, "id"));
        return PageResponse.from(movieRepository.findAll(safePageable).map(MovieResponse::from));
    }

    @Cacheable(cacheNames = RedisConfig.MOVIES_CACHE, key = "#id")
    public MovieResponse getMovieById(Long id) {
        Movie movie = findMovieOrThrow(id);
        return MovieResponse.from(movie);
    }

    @Transactional
    @CacheEvict(cacheNames = RedisConfig.MOVIES_CATALOG_CACHE, allEntries = true)
    public MovieResponse createMovie(CreateMovieRequest request) {
        Movie movie = Movie.create(
                request.title(),
                request.description(),
                request.genre(),
                request.language(),
                request.durationMinutes(),
                request.price(),
                request.releaseDate()
        );
        Movie saved = movieRepository.save(movie);
        return MovieResponse.from(saved);
    }

    @Transactional
    @Caching(
            put = @CachePut(cacheNames = RedisConfig.MOVIES_CACHE, key = "#result.id"),
            evict = @CacheEvict(cacheNames = RedisConfig.MOVIES_CATALOG_CACHE, allEntries = true)
    )
    public MovieResponse updateMovie(Long id, UpdateMovieRequest request) {
        Movie movie = findMovieOrThrow(id);
        movie.updateDetails(
                request.title(),
                request.description(),
                request.genre(),
                request.language(),
                request.durationMinutes(),
                request.price(),
                request.releaseDate()
        );
        return MovieResponse.from(movieRepository.save(movie));
    }

    @Transactional
    @Caching(
            put = @CachePut(cacheNames = RedisConfig.MOVIES_CACHE, key = "#result.id"),
            evict = @CacheEvict(cacheNames = RedisConfig.MOVIES_CATALOG_CACHE, allEntries = true)
    )
    public MovieResponse updateMoviePrice(Long id, PatchMoviePriceRequest request) {
        Movie movie = findMovieOrThrow(id);
        movie.updatePrice(request.price());
        return MovieResponse.from(movieRepository.save(movie));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = RedisConfig.MOVIES_CACHE, key = "#id"),
            @CacheEvict(cacheNames = RedisConfig.MOVIES_CATALOG_CACHE, allEntries = true)
    })
    public void deleteMovie(Long id) {
        Movie movie = findMovieOrThrow(id);
        if (movieShowRepository.existsByMovieId(id)) {
            throw new ConflictException(
                    "MOVIE_HAS_SHOWS",
                    "Cannot delete movie " + id + " because scheduled shows exist"
            );
        }
        movieRepository.delete(movie);
    }

    public PageResponse<MovieResponse> searchMoviesByTitle(String title, Pageable pageable) {
        if (title == null || title.isBlank()) {
            throw new BadRequestException("INVALID_SEARCH_QUERY", "Search title must not be blank");
        }
        Pageable safePageable = sanitizePageable(pageable, Sort.by(Sort.Direction.ASC, "title", "id"));
        return PageResponse.from(
                movieRepository.findByTitleContainingIgnoreCase(title.trim(), safePageable)
                        .map(MovieResponse::from)
        );
    }

    public PageResponse<MovieResponse> filterMoviesByMaxPrice(BigDecimal maxPrice, Pageable pageable) {
        if (maxPrice == null || maxPrice.signum() <= 0) {
            throw new BadRequestException("INVALID_PRICE_FILTER", "maxPrice must be greater than zero");
        }
        Pageable safePageable = sanitizePageable(pageable, Sort.by(Sort.Direction.ASC, "price", "id"));
        return PageResponse.from(
                movieRepository.findByPriceLessThanEqual(maxPrice, safePageable)
                        .map(MovieResponse::from)
        );
    }

    private Movie findMovieOrThrow(Long id) {
        return movieRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MOVIE_NOT_FOUND", "Movie not found with id: " + id));
    }

    private Pageable sanitizePageable(Pageable pageable, Sort defaultSort) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, 20, defaultSort);
        }
        Sort sort = pageable.getSort();
        if (sort.isUnsorted()) {
            return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), defaultSort);
        }

        List<Sort.Order> orders = new ArrayList<>();
        boolean hasIdTieBreaker = false;
        for (Sort.Order order : sort) {
            String property = order.getProperty();
            if (!ALLOWED_SORT_FIELDS.contains(property)) {
                throw new BadRequestException("INVALID_SORT_FIELD", "Unsupported sort field: " + property);
            }
            if ("id".equals(property)) {
                hasIdTieBreaker = true;
            }
            orders.add(order);
        }
        if (!hasIdTieBreaker) {
            orders.add(Sort.Order.asc("id"));
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(orders));
    }
}

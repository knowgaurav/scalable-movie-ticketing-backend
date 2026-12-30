package com.gaurav.ticketing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "movies")
public class Movie {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "movies_seq_gen")
    @SequenceGenerator(name = "movies_seq_gen", sequenceName = "movies_seq", allocationSize = 50)
    private Long id;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(length = 2000)
    private String description;

    @Column(nullable = false, length = 100)
    private String genre;

    @Column(nullable = false, length = 50)
    private String language;

    @Column(name = "duration_minutes", nullable = false)
    private Integer durationMinutes;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "release_date")
    private LocalDate releaseDate;

    @Version
    @Column(nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Movie() {
    }

    public static Movie create(
            String title,
            String description,
            String genre,
            String language,
            int durationMinutes,
            BigDecimal price,
            LocalDate releaseDate
    ) {
        validateTitle(title);
        validateGenre(genre);
        validateLanguage(language);
        validateDuration(durationMinutes);
        validatePrice(price);

        Movie movie = new Movie();
        movie.title = title.trim();
        movie.description = description != null ? description.trim() : null;
        movie.genre = genre.trim();
        movie.language = language.trim();
        movie.durationMinutes = durationMinutes;
        movie.price = price;
        movie.releaseDate = releaseDate;
        return movie;
    }

    public void updateDetails(
            String title,
            String description,
            String genre,
            String language,
            int durationMinutes,
            BigDecimal price,
            LocalDate releaseDate
    ) {
        validateTitle(title);
        validateGenre(genre);
        validateLanguage(language);
        validateDuration(durationMinutes);
        validatePrice(price);

        this.title = title.trim();
        this.description = description != null ? description.trim() : null;
        this.genre = genre.trim();
        this.language = language.trim();
        this.durationMinutes = durationMinutes;
        this.price = price;
        this.releaseDate = releaseDate;
    }

    public void updatePrice(BigDecimal newPrice) {
        validatePrice(newPrice);
        this.price = newPrice;
    }

    private static void validateTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Movie title must not be blank");
        }
    }

    private static void validateGenre(String genre) {
        if (genre == null || genre.isBlank()) {
            throw new IllegalArgumentException("Movie genre must not be blank");
        }
    }

    private static void validateLanguage(String language) {
        if (language == null || language.isBlank()) {
            throw new IllegalArgumentException("Movie language must not be blank");
        }
    }

    private static void validateDuration(int durationMinutes) {
        if (durationMinutes <= 0) {
            throw new IllegalArgumentException("Movie duration must be positive");
        }
    }

    private static void validatePrice(BigDecimal price) {
        Objects.requireNonNull(price, "Movie price must not be null");
        if (price.signum() <= 0) {
            throw new IllegalArgumentException("Movie price must be positive");
        }
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getGenre() {
        return genre;
    }

    public String getLanguage() {
        return language;
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public LocalDate getReleaseDate() {
        return releaseDate;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

package com.gaurav.ticketing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "movie_shows",
        uniqueConstraints = @UniqueConstraint(name = "uk_movie_shows_screen_time", columnNames = {"screen_id", "show_time"})
)
public class MovieShow {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "movie_shows_seq_gen")
    @SequenceGenerator(name = "movie_shows_seq_gen", sequenceName = "movie_shows_seq", allocationSize = 50)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id", nullable = false, foreignKey = @ForeignKey(name = "fk_movie_shows_movie"))
    private Movie movie;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "screen_id", nullable = false, foreignKey = @ForeignKey(name = "fk_movie_shows_screen"))
    private Screen screen;

    @Column(name = "show_time", nullable = false)
    private Instant showTime;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Version
    @Column(nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MovieShow() {
    }

    public static MovieShow create(Movie movie, Screen screen, Instant showTime, BigDecimal price) {
        Objects.requireNonNull(movie, "Movie must not be null");
        Objects.requireNonNull(screen, "Screen must not be null");
        Objects.requireNonNull(showTime, "Show time must not be null");
        Objects.requireNonNull(price, "Show price must not be null");
        if (price.signum() <= 0) {
            throw new IllegalArgumentException("Show price must be positive");
        }

        MovieShow show = new MovieShow();
        show.movie = movie;
        show.screen = screen;
        show.showTime = showTime;
        show.price = price;
        return show;
    }

    public Long getId() {
        return id;
    }

    public Movie getMovie() {
        return movie;
    }

    public Screen getScreen() {
        return screen;
    }

    public Instant getShowTime() {
        return showTime;
    }

    public BigDecimal getPrice() {
        return price;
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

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
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "screens",
        uniqueConstraints = @UniqueConstraint(name = "uk_screens_theater_name", columnNames = {"theater_id", "name"})
)
public class Screen {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "screens_seq_gen")
    @SequenceGenerator(name = "screens_seq_gen", sequenceName = "screens_seq", allocationSize = 50)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "theater_id", nullable = false, foreignKey = @ForeignKey(name = "fk_screens_theater"))
    private Theater theater;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "total_seats", nullable = false)
    private Integer totalSeats;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Screen() {
    }

    public static Screen create(Theater theater, String name, int totalSeats) {
        Objects.requireNonNull(theater, "Theater must not be null");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Screen name must not be blank");
        }
        if (totalSeats <= 0) {
            throw new IllegalArgumentException("Screen total seats must be positive");
        }

        Screen screen = new Screen();
        screen.theater = theater;
        screen.name = name.trim();
        screen.totalSeats = totalSeats;
        return screen;
    }

    public Long getId() {
        return id;
    }

    public Theater getTheater() {
        return theater;
    }

    public String getName() {
        return name;
    }

    public Integer getTotalSeats() {
        return totalSeats;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

package com.gaurav.ticketing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "theaters")
public class Theater {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "theaters_seq_gen")
    @SequenceGenerator(name = "theaters_seq_gen", sequenceName = "theaters_seq", allocationSize = 50)
    private Long id;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(nullable = false, length = 500)
    private String address;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Theater() {
    }

    public static Theater create(String name, String city, String address) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Theater name must not be blank");
        }
        if (city == null || city.isBlank()) {
            throw new IllegalArgumentException("Theater city must not be blank");
        }
        if (address == null || address.isBlank()) {
            throw new IllegalArgumentException("Theater address must not be blank");
        }

        Theater theater = new Theater();
        theater.name = name.trim();
        theater.city = city.trim();
        theater.address = address.trim();
        return theater;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getCity() {
        return city;
    }

    public String getAddress() {
        return address;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

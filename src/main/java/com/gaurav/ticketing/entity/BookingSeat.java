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

@Entity
@Table(
        name = "booking_seats",
        uniqueConstraints = @UniqueConstraint(name = "uk_booking_seats_show_seat", columnNames = {"show_id", "seat_id"})
)
public class BookingSeat {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "booking_seats_seq_gen")
    @SequenceGenerator(name = "booking_seats_seq_gen", sequenceName = "booking_seats_seq", allocationSize = 50)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false, foreignKey = @ForeignKey(name = "fk_booking_seats_booking"))
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "show_id", nullable = false, foreignKey = @ForeignKey(name = "fk_booking_seats_show"))
    private MovieShow show;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seat_id", nullable = false, foreignKey = @ForeignKey(name = "fk_booking_seats_seat"))
    private Seat seat;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BookingSeat() {
    }

    public static BookingSeat create(Booking booking, MovieShow show, Seat seat) {
        Objects.requireNonNull(booking, "Booking must not be null");
        Objects.requireNonNull(show, "Show must not be null");
        Objects.requireNonNull(seat, "Seat must not be null");

        BookingSeat bookingSeat = new BookingSeat();
        bookingSeat.booking = booking;
        bookingSeat.show = show;
        bookingSeat.seat = seat;
        return bookingSeat;
    }

    public Long getId() {
        return id;
    }

    public Booking getBooking() {
        return booking;
    }

    public MovieShow getShow() {
        return show;
    }

    public Seat getSeat() {
        return seat;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

package pt.pentamove.backend.reservation;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import pt.pentamove.backend.passenger.Passenger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** {0a.4.1.d} reservas e viagens: uma reserva tem um ou mais troços, um por operador. */
@Entity
@Table(name = "reservations")
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "passenger_id")
    private Passenger passenger;

    @Column(nullable = false)
    private String origin;

    @Column(nullable = false)
    private String destination;

    @Column(nullable = false, length = 3)
    private String currency = "EUR";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status = ReservationStatus.PENDENTE;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    /** Data e hora de partida da viagem escolhida na pesquisa (pode faltar nas reservas antigas). */
    @Column(name = "departure_at")
    private Instant departureAt;

    @OneToMany(mappedBy = "reservation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("seq ASC")
    private List<ReservationSegment> segments = new ArrayList<>();

    protected Reservation() {
    }

    public Reservation(Passenger passenger, String origin, String destination) {
        this.passenger = passenger;
        this.origin = origin;
        this.destination = destination;
    }

    public Reservation(Passenger passenger, String origin, String destination, Instant departureAt) {
        this(passenger, origin, destination);
        this.departureAt = departureAt;
    }

    public void addSegment(ReservationSegment segment) {
        segment.setReservation(this);
        segments.add(segment);
    }

    /** Total da reserva = soma dos preços dos troços. */
    public BigDecimal getTotal() {
        return segments.stream()
                .map(ReservationSegment::getPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void markAsPaid() {
        this.status = ReservationStatus.PAGA;
    }

    /** Cancela a viagem. Só uma reserva paga pode ser cancelada (os bilhetes são anulados à parte). */
    public void cancel() {
        if (status == ReservationStatus.CANCELADA) {
            throw new IllegalStateException("Esta viagem já foi cancelada.");
        }
        if (status != ReservationStatus.PAGA) {
            throw new IllegalStateException("Só é possível cancelar uma viagem já paga.");
        }
        this.status = ReservationStatus.CANCELADA;
        this.cancelledAt = Instant.now();
    }

    public Long getId() { return id; }
    public Passenger getPassenger() { return passenger; }
    public String getOrigin() { return origin; }
    public String getDestination() { return destination; }
    public String getCurrency() { return currency; }
    public ReservationStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public Instant getDepartureAt() { return departureAt; }
    public List<ReservationSegment> getSegments() { return segments; }
}

package pt.pentamove.backend.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import pt.pentamove.backend.operator.Operator;

import java.math.BigDecimal;

/** Troço de uma reserva: a parte da viagem feita por um operador (ex.: TUB Braga -> Braga). */
@Entity
@Table(name = "reservation_segments")
public class ReservationSegment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id")
    private Reservation reservation;

    /** Ordem do troço na viagem (1, 2, ...). */
    @Column(nullable = false)
    private int seq;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "operator_code")
    private Operator operator;

    @Column(nullable = false)
    private String origin;

    @Column(nullable = false)
    private String destination;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    private String name;

    private String description;

    protected ReservationSegment() {
    }

    public ReservationSegment(int seq, Operator operator, String origin, String destination,
                              BigDecimal price, String name, String description) {
        this.seq = seq;
        this.operator = operator;
        this.origin = origin;
        this.destination = destination;
        this.price = price;
        this.name = name;
        this.description = description;
    }

    void setReservation(Reservation reservation) {
        this.reservation = reservation;
    }

    public Long getId() { return id; }
    public Reservation getReservation() { return reservation; }
    public int getSeq() { return seq; }
    public Operator getOperator() { return operator; }
    public String getOrigin() { return origin; }
    public String getDestination() { return destination; }
    public BigDecimal getPrice() { return price; }
    public String getName() { return name; }
    public String getDescription() { return description; }
}

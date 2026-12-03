package pt.pentamove.backend.ticket;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import pt.pentamove.backend.operator.Operator;
import pt.pentamove.backend.payment.Payment;
import pt.pentamove.backend.reservation.ReservationSegment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** {0a.4.4.d} títulos e validações: um título por troço pago. */
@Entity
@Table(name = "tickets")
public class Ticket {

    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id")
    private Payment payment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "segment_id")
    private ReservationSegment segment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "operator_code")
    private Operator operator;

    @Column(nullable = false)
    private String origin;

    @Column(nullable = false)
    private String destination;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "qr_code", nullable = false)
    private String qrCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketStatus status;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    protected Ticket() {
    }

    public Ticket(Payment payment, ReservationSegment segment) {
        this.id = UUID.randomUUID().toString();
        this.payment = payment;
        this.segment = segment;
        this.operator = segment.getOperator();
        this.origin = segment.getOrigin();
        this.destination = segment.getDestination();
        this.amount = segment.getPrice();
        this.currency = payment.getCurrency();
        this.qrCode = "PENTAMOVE|" + operator.getCode() + "|" + id;
        this.status = TicketStatus.VALIDO;
        this.issuedAt = Instant.now();
    }

    public String getId() { return id; }
    public Payment getPayment() { return payment; }
    public ReservationSegment getSegment() { return segment; }
    public Operator getOperator() { return operator; }
    public String getOrigin() { return origin; }
    public String getDestination() { return destination; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getQrCode() { return qrCode; }
    public TicketStatus getStatus() { return status; }
    public Instant getIssuedAt() { return issuedAt; }
}

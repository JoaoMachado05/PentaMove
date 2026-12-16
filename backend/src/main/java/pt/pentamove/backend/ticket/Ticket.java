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

    /** Identificador do título no sistema do operador (UC 4.4: "o operador devolve o identificador do título"). */
    @Column(name = "operator_ref")
    private String operatorRef;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketStatus status;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    /** Quando o validador leu o título (fica vazio enquanto não for usado). */
    @Column(name = "used_at")
    private Instant usedAt;

    /**
     * O passageiro limpou o histórico: o título deixa de aparecer na app, mas o registo fica guardado
     * (é preciso para a repartição de receitas por operador e para auditoria).
     */
    @Column(name = "hidden", nullable = false)
    private boolean hidden = false;

    protected Ticket() {
    }

    public Ticket(Payment payment, ReservationSegment segment, String operatorRef) {
        this.id = UUID.randomUUID().toString();
        this.operatorRef = operatorRef;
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

    /**
     * Validação a bordo (Cenário 2, UC 4.6): o título passa a UTILIZADO.
     * Um título já usado ou anulado é recusado (UC 4.6 FA2).
     */
    public void markAsUsed() {
        if (status == TicketStatus.UTILIZADO) {
            throw new IllegalStateException("Este bilhete já foi utilizado.");
        }
        if (status == TicketStatus.ANULADO) {
            throw new IllegalStateException("Este bilhete foi anulado e já não é válido.");
        }
        this.status = TicketStatus.UTILIZADO;
        this.usedAt = Instant.now();
    }

    /** Anulação do título quando a viagem é cancelada (compensação do Cenário 1). */
    public void annul() {
        if (status == TicketStatus.UTILIZADO) {
            throw new IllegalStateException("Não é possível anular um bilhete já utilizado.");
        }
        this.status = TicketStatus.ANULADO;
    }

    /** Esconde o título do histórico do passageiro. Um título ainda válido não pode ser escondido. */
    public void hideFromHistory() {
        if (status == TicketStatus.VALIDO) {
            throw new IllegalStateException("Um bilhete por usar não pode ser removido do histórico.");
        }
        this.hidden = true;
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
    public String getOperatorRef() { return operatorRef; }
    public TicketStatus getStatus() { return status; }
    public Instant getIssuedAt() { return issuedAt; }
    public Instant getUsedAt() { return usedAt; }
    public boolean isHidden() { return hidden; }
}

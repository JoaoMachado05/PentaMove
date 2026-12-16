package pt.pentamove.backend.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import pt.pentamove.backend.reservation.Reservation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** {0a.4.2.d} transações e movimentos: um pagamento de uma reserva. */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id")
    private Reservation reservation;

    @Column(nullable = false)
    private String method;

    @Column(name = "phone_number")
    private String phoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    /** Quando o valor foi devolvido, depois de a emissão dos títulos falhar (UC 4.2 FA4). */
    @Column(name = "refunded_at")
    private Instant refundedAt;

    @Column(name = "failure_reason")
    private String failureReason;

    protected Payment() {
    }

    public Payment(Reservation reservation, String method, String phoneNumber) {
        this.id = UUID.randomUUID().toString();
        this.reservation = reservation;
        this.method = method;
        this.phoneNumber = phoneNumber;
        this.status = PaymentStatus.PEDIDO_RECEBIDO;
        this.amount = reservation.getTotal();
        this.currency = reservation.getCurrency();
        this.receivedAt = Instant.now();
    }

    public void confirm() {
        this.status = PaymentStatus.PAGAMENTO_CONFIRMADO;
        this.confirmedAt = Instant.now();
        this.reservation.markAsPaid();
    }

    public boolean isConfirmed() {
        return status == PaymentStatus.PAGAMENTO_CONFIRMADO;
    }

    /** Compensação (UC 4.2 FA4): a emissão falhou, por isso o valor é devolvido (simulado). */
    public void refund(String reason) {
        if (!isConfirmed()) {
            throw new IllegalStateException("Só é possível devolver um pagamento confirmado.");
        }
        this.status = PaymentStatus.PAGAMENTO_REEMBOLSADO;
        this.refundedAt = Instant.now();
        this.failureReason = reason == null || reason.length() <= 255 ? reason : reason.substring(0, 255);
    }

    public String getId() { return id; }
    public Reservation getReservation() { return reservation; }
    public String getMethod() { return method; }
    public String getPhoneNumber() { return phoneNumber; }
    public PaymentStatus getStatus() { return status; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public Instant getRefundedAt() { return refundedAt; }
    public String getFailureReason() { return failureReason; }
}

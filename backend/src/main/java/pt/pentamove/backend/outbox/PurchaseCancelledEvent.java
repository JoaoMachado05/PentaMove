package pt.pentamove.backend.outbox;

import java.math.BigDecimal;
import java.time.Instant;

/** Compensação concluída (UC 4.2 FA4): a reserva foi anulada e o valor devolvido. Serve para notificar o passageiro. */
public record PurchaseCancelledEvent(
        String eventType,
        String paymentId,
        Long reservationId,
        String origin,
        String destination,
        BigDecimal refundedAmount,
        String currency,
        String reason,
        String cancelledAt
) {
    public static PurchaseCancelledEvent of(String paymentId, Long reservationId, String origin, String destination,
                                            BigDecimal refundedAmount, String currency, String reason) {
        return new PurchaseCancelledEvent("COMPRA_ANULADA", paymentId, reservationId, origin, destination,
                refundedAmount, currency, reason, Instant.now().toString());
    }
}
